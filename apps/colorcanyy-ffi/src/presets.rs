//! Presets: the list, what one looks like on a photo, applying one with an amount, and reading preset files.
//!
//! An applied preset is one step of the photo's history. Its label holds the preset's name and the amount, and the
//! settings of the step before it are the ones the preset went on: nothing else is stored.

use crate::export::size_only;
use crate::import::{read_file, solve_upright, upright_is_open};
use crate::{Editor, EditorError, PixelImage, catch, check_photo, commands, digital, limits, unsaved};
use lightcraft_engine::catalog::{Op, Photo, PhotoId};
use lightcraft_engine::cmd::mask_effect_files::is_local_xmp;
use lightcraft_engine::develop::{ColorGrading, DevelopSettings, MaskShape, Preset, Spot, Upright};
use lightcraft_engine::export::output_size;
use lightcraft_engine::media::SourceLevel;
use lightcraft_engine::pipeline::SourceInfo;
use lightcraft_engine::preset_import::read_presets;
use lightcraft_engine::presets::{apply_preset_to_photo, apply_preset_to_photo_reporting, profile};
use lightcraft_engine::profile_refs;
use lightcraft_engine::{RenderJob, Session};
use serde_json::Value;
use std::path::Path;
use std::sync::{Arc, PoisonError};

/// One preset of the list.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct PresetInfo {
    pub id: String,
    pub name: String,
    pub group: String,
    pub favorite: bool,
    /// Comes with the app: it can be neither renamed nor deleted.
    pub built_in: bool,
}

impl PresetInfo {
    fn from_preset(preset: &Preset) -> Self {
        Self { id: preset.id.clone(), name: preset.name.clone(), group: preset.group.clone(), favorite: preset.favorite, built_in: preset.builtin }
    }
}

/// A preset and how strongly it is applied, in percent (0 to 200).
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct PresetAmount {
    pub preset_id: String,
    pub amount: u32,
}

/// What a preset file brought.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct PresetImportResult {
    pub imported: Vec<PresetInfo>,
    /// How many of its presets the list already had.
    pub already_there: u32,
    /// The ids of the imported presets that also set something this app cannot do.
    pub incomplete: Vec<String>,
}

fn step_label(name: &str, amount: u32) -> String {
    format!("Preset: {name} {amount}%")
}

/// The name and the amount in a [`step_label`].
fn read_label(label: &str) -> Option<(&str, u32)> {
    let (name, amount) = label.strip_prefix("Preset: ")?.strip_suffix('%')?.rsplit_once(' ')?;
    Some((name, amount.parse().ok()?))
}

/// The applied preset, if nothing was changed after it: its place in the history, its name then and its amount.
fn applied_step(photo: &Photo) -> Option<(usize, &str, u32)> {
    let at = photo.history_index().filter(|at| *at > 0)?;
    let step = photo.history.get(at)?;
    let (name, amount) = read_label(&step.label)?;
    (step.settings == photo.develop).then_some((at, name, amount))
}

/// The settings a preset goes on: those from before the applied one.
fn base(photo: &Photo) -> &Arc<DevelopSettings> {
    let before = applied_step(photo).and_then(|(at, ..)| photo.history.get(at - 1));
    before.map_or(&photo.develop, |step| &step.settings)
}

/// Grade with the photo's colours `was` and the preset's as colours. The engine moves hue and saturation like any two
/// numbers, and half of a blue is a green. Up to 100 % the two are mixed, a hue counting as much as it is saturated: a
/// preset the user saved has hue 0 where it has no colour. Above, the preset's own colour gets stronger.
fn blend_grading(next: &mut ColorGrading, was: &ColorGrading, preset: &Preset, amount: f64) {
    for (name, was, wheel) in [
        ("shadows", was.shadows, &mut next.shadows),
        ("midtones", was.midtones, &mut next.midtones),
        ("highlights", was.highlights, &mut next.highlights),
        ("global", was.global, &mut next.global),
    ] {
        let named = |key: &str| preset.settings.pointer(&format!("/grading/{name}/{key}")).and_then(Value::as_f64);
        let (hue, sat) = (named("hue"), named("sat"));
        if hue.is_none() && sat.is_none() {
            continue;
        }
        let own_hue = hue.unwrap_or(was.hue).clamp(0.0, 360.0);
        let own_sat = sat.unwrap_or(was.sat).clamp(0.0, 100.0);
        if amount >= 1.0 {
            wheel.hue = own_hue;
            if sat.is_some() {
                wheel.sat = (own_sat * amount).min(100.0);
            }
            continue;
        }
        let part = |hue: f64, sat: f64| (sat * hue.to_radians().cos(), sat * hue.to_radians().sin());
        let (a, b) = (part(was.hue, was.sat * (1.0 - amount)), part(own_hue, own_sat * amount));
        let (x, y) = (a.0 + b.0, a.1 + b.1);
        // the way through sine and cosine leaves a rest far below what a slider can be set to
        let round = |value: f64| (value * 1e6).round() / 1e6;
        wheel.sat = round(x.hypot(y));
        // two colours that cancel out have no hue
        wheel.hue = if wheel.sat > 0.0 { round(y.atan2(x).to_degrees().rem_euclid(360.0)) } else { own_hue };
    }
}

/// The photo's settings with `preset` in place of the applied one.
fn compose(photo: &Photo, info: &SourceInfo, preset: &Preset, amount: u32) -> DevelopSettings {
    let mut base = base(photo).clone();
    // at 0 % a preset changes nothing, an earlier flash included
    if amount > 0 {
        base = Arc::new(digital::without_flash(&base));
    }
    let added = photo.import_look.as_ref().map(|_| photo.import_defaults());
    let mut next = apply_preset_to_photo(preset, &base, added.as_ref(), f64::from(amount) / 100.0, info);
    if amount > 0 {
        blend_grading(&mut next.grading, &added.as_ref().unwrap_or(&base).grading, preset, f64::from(amount) / 100.0);
    }
    // What an automatic perspective worked out holds for one photo and one kind of it: a preset can bring another's.
    if !matches!(next.geometry.upright, Upright::Off | Upright::Guided) {
        next.geometry.upright_transform = base.geometry.upright_transform.filter(|_| base.geometry.upright == next.geometry.upright);
    }
    next
}

/// The preset's name, and the settings `photo_id` has with it.
fn with_preset(session: &Session, photo_id: u64, preset_id: &str, amount: u32) -> Result<(String, DevelopSettings), EditorError> {
    let invalid = |why: String| EditorError::InvalidRequest(why);
    let id = PhotoId(photo_id);
    check_photo(session, photo_id)?;
    let photo = session.catalog.photo(id).ok_or_else(|| invalid(format!("no such photo {photo_id}")))?;
    let preset = session.presets.iter().find(|p| p.id == preset_id).ok_or_else(|| invalid(format!("no such preset {preset_id}")))?;
    if amount > 200 {
        return Err(invalid(format!("a preset is applied at 0 to 200 percent, not {amount}")));
    }
    Ok((preset.name.clone(), compose(photo, &session.source_info(id), preset, amount)))
}

/// The photo as `preset` would leave it, or as it is without one.
pub(crate) fn shown(session: &Session, photo_id: u64, preset: Option<&PresetAmount>) -> Result<Arc<Photo>, EditorError> {
    check_photo(session, photo_id)?;
    let photo = session.catalog.photo(PhotoId(photo_id)).cloned();
    let mut photo = photo.ok_or_else(|| EditorError::InvalidRequest(format!("no such photo {photo_id}")))?;
    if let Some(preset) = preset {
        let (_, settings) = with_preset(session, photo_id, &preset.preset_id, preset.amount)?;
        Arc::make_mut(&mut photo).develop = Arc::new(settings);
    }
    Ok(photo)
}

/// The render of `photo` with the settings it holds here, which are not the ones in the catalog.
pub(crate) fn job(session: &mut Session, photo: &Photo, max_w: usize, max_h: usize) -> Option<RenderJob> {
    let mut job = session.preview_job(photo.id, max_w, max_h, true, &photo.develop)?;
    // The engine picks the copy of the photo to draw from by the crop in the catalog: a tighter one needs a larger copy.
    let (w, h) = output_size(photo, &size_only(None));
    let needed = max_w.max(max_h) as f64 * f64::from(photo.width.max(photo.height)) / w.max(h).max(1) as f64;
    let level = SourceLevel::for_size(needed as usize);
    if level != job.level {
        job.level = level;
        job.source = session.media.source_ref(photo, level);
    }
    Some(job)
}

/// Whether the applied step holds `composed`. What recording a step works out or moves along with the photo is left out:
/// where masks, spots and red eyes lie, the automatic perspective, the denoiser.
fn is_applied(mut composed: DevelopSettings, step: &DevelopSettings) -> bool {
    let masks = |d: &DevelopSettings| d.masks.iter().map(|m| (m.name.clone(), m.adjust)).collect::<Vec<_>>();
    if masks(&composed) != masks(step) || composed.spots.len() != step.spots.len() || composed.red_eye.len() != step.red_eye.len() {
        return false;
    }
    composed.masks.clone_from(&step.masks);
    composed.spots.clone_from(&step.spots);
    composed.red_eye.clone_from(&step.red_eye);
    composed.geometry.upright_transform = step.geometry.upright_transform;
    composed.enhance.denoise_model.clone_from(&step.enhance.denoise_model);
    composed == *step
}

/// Whether the library can read `change` again once it is saved. A number too large for its field is written as nothing,
/// and one such record keeps the whole library from opening.
pub(crate) fn reads_back(change: &Op) -> bool {
    serde_json::to_string(change).is_ok_and(|text| serde_json::from_str::<Op>(&text).is_ok())
}

/// How deep a preset's settings go.
fn depth(settings: &Value) -> usize {
    match settings {
        Value::Array(items) => 1 + items.iter().map(depth).max().unwrap_or(0),
        Value::Object(fields) => 1 + fields.values().map(depth).max().unwrap_or(0),
        _ => 0,
    }
}

/// How much there is to draw one by one. Fifty points of a painted line take about as long as a spot.
fn pieces(d: &DevelopSettings) -> usize {
    pieces_with(d, mask_points(d))
}

/// [`pieces`] as if the masks had `mask_points` painted points.
pub(crate) fn pieces_with(d: &DevelopSettings, mask_points: usize) -> usize {
    let strokes = d.lens_blur.focus_strokes.iter().chain(&d.lens_blur.blur_strokes).map(|s| s.points.len());
    let points: usize = strokes.chain(d.spots.iter().map(|s| s.points.len())).sum();
    d.spots.len() + d.masks.iter().map(|m| m.components.len()).sum::<usize>() + (mask_points + points) / 50
}

/// The points of all lines painted in masks.
pub(crate) fn mask_points(d: &DevelopSettings) -> usize {
    let parts = d.masks.iter().flat_map(|m| &m.components);
    parts.filter_map(|c| if let MaskShape::Brush { strokes } = &c.shape { Some(strokes) } else { None }).flatten().map(|s| s.points.len()).sum()
}

/// Whether the settings ask for a model or for a profile of the user's own: the app has neither.
fn needs_more(d: &DevelopSettings) -> bool {
    use MaskShape::{DepthRange, Landscape, Object, People, Prompt};
    let mut parts = d.masks.iter().flat_map(|m| &m.components);
    parts.any(|c| matches!(c.shape, Object { .. } | Prompt { .. } | People { .. } | Landscape { .. } | DepthRange { .. }))
        || d.enhance.denoise_enabled()
        || d.optics.ai_defringe_enabled()
        || profile(&d.profile.id).is_none()
}

/// Take out the spots without a point: the engine draws nothing for them, and the app counts on a first one.
fn leave_out_pointless_spots(settings: &mut Value) {
    let Some(spots) = settings.get_mut("spots").and_then(Value::as_array_mut) else { return };
    let before = spots.len();
    spots.retain(|spot| !serde_json::from_value::<Spot>(spot.clone()).is_ok_and(|spot| spot.points.is_empty()));
    // an empty list would take the photo's own spots away
    if spots.is_empty() && before > 0 {
        settings.as_object_mut().map(|all| all.remove("spots"));
    }
}

/// A name out of a file, made one the app could have given.
fn given_name(name: &str) -> String {
    let name: String = name.trim().chars().take(commands::MAX_NAME).collect();
    if name.is_empty() { "Preset".into() } else { name.trim_end().into() }
}

/// The presets in a file, each with whether it also sets something this app cannot do.
fn presets_in(name: &str, bytes: &[u8]) -> Result<Vec<(Preset, bool)>, EditorError> {
    if name.to_ascii_lowercase().ends_with(".xmp") && is_local_xmp(&String::from_utf8_lossy(bytes)) {
        return Err(EditorError::Unsupported("settings for a brush, not for a photo".into()));
    }
    let found = read_presets(name, bytes, None).map_err(EditorError::Corrupt)?;
    if found.is_empty() {
        return Err(EditorError::Corrupt("no presets in this file".into()));
    }
    if found.len() > limits::MAX_PRESETS_PER_FILE {
        return Err(EditorError::TooLarge(format!("{} presets in one file, limit is {}", found.len(), limits::MAX_PRESETS_PER_FILE)));
    }
    found
        .into_iter()
        .map(|mut found| {
            let preset = &mut found.preset;
            // Everything the user saved is in one file, whose reader stops at 128 levels and would then lose it all.
            if depth(&preset.settings) > 32 {
                return Err(EditorError::Corrupt("a preset is nested too deeply".into()));
            }
            // An id is the list's to give: a file could name another preset's.
            preset.id.clear();
            preset.name = given_name(&preset.name);
            preset.group = given_name(&preset.group);
            // The app has no profiles of the user's own.
            if let Some((resolved, _)) = profile_refs::apply(&mut preset.settings, &[]) {
                let look = preset.settings.pointer("/profile/look").cloned().unwrap_or_default();
                found.unmapped.retain(|what| what != "Look");
                found.unmapped.extend(profile_refs::report(&look, &resolved));
            }
            leave_out_pointless_spots(&mut preset.settings);
            let (made, left_out) = apply_preset_to_photo_reporting(preset, &DevelopSettings::default(), None, 1.0, &SourceInfo::default());
            let saved = Op::SetDevelop { id: PhotoId(0), settings: Arc::new(made.clone()), label: String::new(), edited: None };
            if left_out.merge_failed || !reads_back(&saved) {
                return Err(EditorError::Corrupt("a preset holds settings of the wrong kind".into()));
            }
            if pieces(&made) > limits::MAX_PRESET_PIECES {
                return Err(EditorError::TooLarge(format!("a preset has {} spots and parts of masks", pieces(&made))));
            }
            // An automatic white balance would have to be measured on the photo.
            let wb = |key| preset.settings.pointer(&format!("/wb/{key}"));
            let measures = wb("mode").and_then(Value::as_str) == Some("auto") && wb("temp").is_none();
            Ok((found.preset, !found.unmapped.is_empty() || left_out.masks_skipped > 0 || measures || needs_more(&made)))
        })
        .collect()
}

#[uniffi::export]
impl Editor {
    /// Every preset: the app's own, then the user's.
    pub fn presets(&self) -> Result<Vec<PresetInfo>, EditorError> {
        catch("Editor::presets", || {
            let session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            Ok(session.presets.iter().map(PresetInfo::from_preset).collect())
        })
    }

    /// The photo with the preset at 100 %, at most `long_edge` and never more than 512 pixels long. It does not change
    /// when a preset is applied: it is drawn on the settings from before that one.
    pub fn preset_thumbnail(&self, photo_id: u64, preset_id: String, long_edge: u32) -> Result<PixelImage, EditorError> {
        catch("Editor::preset_thumbnail", || {
            if long_edge == 0 {
                return Err(EditorError::InvalidRequest("thumbnail long_edge must be non-zero".into()));
            }
            let rendered = self.run_render(|session| {
                let (_, settings) = with_preset(session, photo_id, &preset_id, 100)?;
                Ok(session.variant_job(PhotoId(photo_id), &settings, long_edge as usize))
            })?;
            PixelImage::from_rendered(rendered)
        })
    }

    /// Put the preset on the photo at `amount` percent, in place of the applied one: the same step of the history then
    /// holds the new one.
    pub fn apply_preset(&self, photo_id: u64, preset_id: String, amount: u32) -> Result<(), EditorError> {
        catch("Editor::apply_preset", || {
            let id = PhotoId(photo_id);
            let mut solved = None;
            loop {
                let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
                check_photo(&session, photo_id)?;
                // a running drag is a step of its own
                session.end_interaction()?;
                let (name, mut next) = with_preset(&session, photo_id, &preset_id, amount)?;
                let label = step_label(&name, amount);
                let Some(photo) = session.catalog.photo(id).cloned() else { continue };
                let applied = applied_step(&photo).map(|(at, ..)| at);
                let step = applied.and_then(|at| photo.history.get(at));
                if step.is_some_and(|step| step.label == label && is_applied(next.clone(), &step.settings)) {
                    // recording it again would only drop the steps that can be redone
                    return Ok(session.persist()?);
                }
                if upright_is_open(&next.geometry) {
                    match solved.take() {
                        Some((settings, transform)) if settings == next => next.geometry.upright_transform = transform,
                        _ => {
                            let mut drawn = (*photo).clone();
                            drawn.develop = Arc::new(next.clone());
                            let source = session.media.source_ref(&drawn, SourceLevel::Preview);
                            let info = session.source_info(id);
                            drop(session);
                            // Decoding takes long: nobody waits for it, and what changes meanwhile is looked at again.
                            let transform = solve_upright(source, info, &next)?;
                            solved = Some((next, transform));
                            continue;
                        }
                    }
                }
                // Recording a step moves its masks, which can make a number too large.
                if session.develop_op(id, next.clone(), &label).is_some_and(|step| !reads_back(&step)) {
                    return Err(EditorError::Corrupt(format!("preset {preset_id} holds numbers that cannot be saved")));
                }
                if let Some(at) = applied {
                    let back = Op::SetDevelop { id, settings: base(&photo).clone(), label: label.clone(), edited: photo.edited.clone() };
                    session.commit(&label, Op::Batch { ops: vec![back, Op::SetHistoryCursor { id, cursor: Some(at - 1) }] })?;
                }
                let step = session.develop_op(id, next, &label);
                session.commit(&label, step.ok_or_else(|| EditorError::Internal(format!("photo {photo_id} is gone")))?)?;
                return Ok(session.persist()?);
            }
        })
    }

    /// The applied preset and its amount; none once anything else was changed, or when the preset was deleted.
    pub fn applied_preset(&self, photo_id: u64) -> Result<Option<PresetAmount>, EditorError> {
        catch("Editor::applied_preset", || {
            let session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            let photo = shown(&session, photo_id, None)?;
            let Some((_, name, amount)) = applied_step(&photo) else { return Ok(None) };
            let info = session.source_info(photo.id);
            let is_it = |preset: &&Preset| is_applied(compose(&photo, &info, preset, amount), &photo.develop);
            let of = |preset: &Preset| Some(PresetAmount { preset_id: preset.id.clone(), amount });
            if let Some(preset) = session.presets.iter().filter(|p| p.name == name).find(is_it) {
                return Ok(of(preset));
            }
            // At 0 % every preset leaves the same settings.
            if base(&photo) == &photo.develop {
                return Ok(None);
            }
            // It may have another name by now. Trying all of them can take long: nobody waits for it.
            let others = session.presets.to_vec();
            drop(session);
            Ok(others.iter().find(is_it).and_then(of))
        })
    }

    /// Add the presets of a `.lcpreset` or `.xmp` file to the list. One that is damaged brings none of them.
    pub fn import_presets(&self, path: String) -> Result<PresetImportResult, EditorError> {
        catch("Editor::import_presets", || {
            let file = Path::new(&path);
            let extension = file.extension().and_then(|e| e.to_str()).unwrap_or_default().to_ascii_lowercase();
            if !matches!(extension.as_str(), "lcpreset" | "xmp") || file.is_dir() {
                return Err(EditorError::Unsupported("only .lcpreset and .xmp files hold presets".into()));
            }
            let (name, bytes) = read_file(&path, limits::MAX_PRESET_BYTES)?;
            let (presets, incomplete): (Vec<Preset>, Vec<bool>) = presets_in(name, &bytes)?.into_iter().unzip();

            let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            let ids = session.add_presets_each(presets);
            session.persist()?;
            unsaved(&session)?;
            let imported = ids.iter().flatten().filter_map(|id| session.presets.iter().find(|p| p.id == *id)).map(PresetInfo::from_preset).collect();
            Ok(PresetImportResult {
                imported,
                already_there: ids.iter().filter(|id| id.is_none()).count() as u32,
                incomplete: ids.into_iter().zip(incomplete).filter_map(|(id, incomplete)| id.filter(|_| incomplete)).collect(),
            })
        })
    }
}
