//! Validated, self-cleaning photo import into the library's `Originals` folder.

use crate::presets::{mask_points, pieces_with, reads_back};
use crate::{Editor, EditorError, PhotoInfo, catch, limits};
use lightcraft_codecs::{DecodeOptions, Error, Format};
use lightcraft_engine::catalog::{Op, PhotoId, Source};
use lightcraft_engine::develop::{DevelopSettings, Geometry, Upright};
use lightcraft_engine::media::{ProbeInfo, SourceLevel, SourceRef};
use lightcraft_engine::pipeline::{SourceInfo, upright};
use lightcraft_engine::{EngineError, Session};
use lightcraft_geom::Homography;
use serde_json::{Value, json};
use std::collections::HashMap;
use std::io::{Read, Write};
use std::path::{Component, Path};
use std::sync::{Arc, PoisonError};

/// Outcome of importing one photo.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct ImportResult {
    pub photo: PhotoInfo,
    pub already_in_library: bool,
    /// The file came with more spots and masks than can be drawn: the photo was added without any of them.
    #[uniffi(default = false)]
    pub spots_and_masks_left_out: bool,
}

fn has_image_extension(path: &Path) -> bool {
    let extension = path.extension().and_then(|e| e.to_str()).unwrap_or_default();
    ["jpg", "jpeg", "png", "webp", "tif", "tiff"].iter().any(|known| extension.eq_ignore_ascii_case(known))
}

/// Write the file and wait until it is on the disk: its record, written after it, must not outlive it.
fn write_synced(path: &Path, bytes: &[u8]) -> std::io::Result<()> {
    let mut file = std::fs::File::create(path)?;
    file.write_all(bytes)?;
    file.sync_all()?;
    // the folder's entry for it too, where a folder can be opened
    if let Some(folder) = path.parent().and_then(|p| std::fs::File::open(p).ok()) {
        let _ = folder.sync_all();
    }
    Ok(())
}

/// Why a raw photo whose pixels cannot be decoded is refused: damaged, or of a kind the engine does not read.
fn raw_refusal(bytes: &[u8]) -> EditorError {
    match lightcraft_raw::decode(bytes) {
        Err(lightcraft_raw::RawError::Unsupported(why)) => EditorError::Unsupported(why),
        Err(e) => EditorError::Corrupt(e.to_string()),
        Ok(_) => EditorError::Corrupt("the raw photo cannot be developed".into()),
    }
}

fn is_empty_array(report: &Value, key: &str) -> bool {
    match report.get(key) {
        None | Some(Value::Null) => true,
        Some(Value::Array(items)) => items.is_empty(),
        Some(_) => false,
    }
}

fn single_imported_id(report: &Value) -> Option<u64> {
    if !is_empty_array(report, "duplicates") || !is_empty_array(report, "restored") || !is_empty_array(report, "failed") {
        return None;
    }
    let imported = report.get("imported")?.as_array()?;
    if imported.len() != 1 {
        return None;
    }
    imported.first()?.as_u64()
}

/// Whether the library could read back what `import` records of the photo that `probes` describe. Tried without a library:
/// a record is saved together with the command that makes it, and one bad record keeps the whole library from opening.
fn can_be_recorded(import: &Value, probes: HashMap<String, ProbeInfo>) -> Result<bool, EditorError> {
    let mut trial = Session::new().with_fs();
    trial.import_probes = probes;
    trial.execute("library.import", import)?;
    Ok(trial.catalog.photos().all(|p| reads_back(&Op::AddPhoto { photo: Box::new((**p).clone()) })))
}

/// Take the spots without a point off a new photo: nothing is drawn for them, and the app counts on a first one. Take the
/// spots, masks and painted lines off one that came with too many to draw; whether it did.
fn leave_out_excess(session: &mut Session, id: PhotoId) -> Result<bool, EngineError> {
    let Some((mut settings, edited)) = session.catalog.photo(id).map(|p| ((*p.develop).clone(), p.edited.clone())) else { return Ok(false) };
    let before = settings.spots.len();
    settings.spots.retain(|spot| !spot.points.is_empty());
    let excess = pieces_with(&settings, 0) > limits::MAX_PRESET_PIECES || mask_points(&settings) > limits::MAX_PHOTO_MASK_POINTS;
    if excess {
        settings.spots.clear();
        settings.masks.clear();
        settings.lens_blur.focus_strokes.clear();
        settings.lens_blur.blur_strokes.clear();
    } else if settings.spots.len() == before {
        return Ok(false);
    }
    session.commit("Import", Op::SetDevelop { id, settings: Arc::new(settings), label: "Import".into(), edited })?;
    Ok(excess)
}

/// The name and the content of the file at `path`.
pub(crate) fn read_file(path: &str, max_bytes: u64) -> Result<(&str, Vec<u8>), EditorError> {
    // `Path::file_name` strips trailing slashes, so reject them on the raw string first.
    if path.ends_with('/') || path.ends_with('\\') {
        return Err(EditorError::InvalidRequest("import path must name a file".into()));
    }
    let src = Path::new(path);
    if !src.is_absolute() || !matches!(src.components().next_back(), Some(Component::Normal(_))) {
        return Err(EditorError::InvalidRequest("import path must be an absolute file path".into()));
    }
    let Some(name) = src.file_name().and_then(|n| n.to_str()).filter(|n| !n.is_empty()) else {
        return Err(EditorError::InvalidRequest("import path has no valid file name".into()));
    };
    let meta = std::fs::metadata(src).map_err(|e| EditorError::InvalidRequest(format!("cannot read {path}: {e}")))?;
    if !meta.is_file() {
        return Err(EditorError::InvalidRequest(format!("{path} is not a regular file")));
    }
    if meta.len() > max_bytes {
        return Err(EditorError::TooLarge(format!("file is {} bytes, limit is {max_bytes}", meta.len())));
    }

    let mut bytes = Vec::new();
    std::fs::File::open(src)?.take(max_bytes + 1).read_to_end(&mut bytes)?;
    if bytes.len() as u64 > max_bytes {
        return Err(EditorError::TooLarge(format!("file is over {max_bytes} bytes")));
    }
    Ok((name, bytes))
}

/// Whether the settings name an automatic perspective correction without holding it.
pub(crate) fn upright_is_open(geometry: &Geometry) -> bool {
    !matches!(geometry.upright, Upright::Off | Upright::Guided) && geometry.upright_transform.is_none()
}

/// The automatic perspective correction `develop` names, worked out on the photo's pixels.
pub(crate) fn solve_upright(source: SourceRef, info: SourceInfo, develop: &DevelopSettings) -> Result<Option<Homography>, EditorError> {
    let source = source.load_source().map_err(EditorError::Corrupt)?;
    Ok(upright::resolve(&source.image, &source.info_or(info), develop).geometry.upright_transform)
}

impl Editor {
    /// A raw photo edited in another program can name an automatic perspective correction without holding it, and has
    /// its masks on the photo after the lens correction. A render works both out for itself; stored, they are also what
    /// [`Editor::to_photo`] and [`Editor::to_screen`] go by, and what the photo's history starts from.
    fn settle_geometry(&self, id: PhotoId) -> Result<(), EditorError> {
        let (develop, source, info) = {
            let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            let Some(photo) = session.catalog.photo(id).cloned() else { return Ok(()) };
            let open = upright_is_open(&photo.develop.geometry);
            if !open && photo.develop.masks.iter().all(|m| m.on_photo) {
                return Ok(());
            }
            let source = open.then(|| session.media.source_ref(&photo, SourceLevel::Preview));
            (photo.develop.clone(), source, session.source_info(id))
        };
        // Decoding takes long: nobody waits for it.
        let found = match source {
            Some(source) => solve_upright(source, info, &develop)?,
            None => None,
        };
        let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
        let Some((now, edited)) = session.catalog.photo(id).map(|p| (p.develop.clone(), p.edited.clone())) else { return Ok(()) };
        let mut drawn = (*now).clone();
        if upright_is_open(&drawn.geometry) {
            drawn.geometry.upright_transform = found;
        }
        let mut settled = drawn.clone();
        session.attach_masks(id, &drawn, &mut settled);
        let step = Op::SetDevelop { id, settings: Arc::new(settled), label: "Import".into(), edited };
        // moving a mask can make a number too large
        if !reads_back(&step) {
            return Err(EditorError::Corrupt("the photo's masks hold numbers that cannot be saved".into()));
        }
        Ok(session.commit("Import", step)?)
    }

    fn cleanup_failed_import(&self, dest: &Path, dest_dir: &Path) {
        {
            let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            let ids: Vec<PhotoId> =
                session.catalog.photos().filter(|p| matches!(&p.source, Source::File { path } if Path::new(path) == dest)).map(|p| p.id).collect();
            if !ids.is_empty() {
                // Not `photo.deletePermanently`: that command ends the user's drag and moves the selection.
                let op = session.catalog.delete_photos_permanently_ops(&ids);
                let _ = session.commit("Delete Permanently", op);
                // A record still on the disk would come back at the next start: it keeps its file.
                if session.persist().and_then(|()| session.flush_log()).is_err() {
                    return;
                }
            }
        }
        let _ = std::fs::remove_file(dest);
        let _ = std::fs::remove_dir(dest_dir);
    }
}

#[uniffi::export]
impl Editor {
    /// Verify that a file's pixels decode, copy it into the library's `Originals` folder and catalogue it.
    pub fn import_photo(&self, path: String) -> Result<ImportResult, EditorError> {
        catch("Editor::import_photo", || {
            let mut files = self.files.lock().unwrap_or_else(PoisonError::into_inner);
            let (name, bytes) = read_file(&path, limits::max_file_bytes(self.device_ram_bytes))?;

            if lightcraft_raw::probe(&bytes).is_none() {
                match lightcraft_codecs::sniff(&bytes) {
                    Some(fmt) if fmt.not_decodable().is_none() => {}
                    Some(fmt) => return Err(EditorError::Unsupported(format!("{fmt:?} is not supported"))),
                    // A file named as a photo we open, that holds none, is damaged rather than of another kind.
                    None if has_image_extension(Path::new(name)) => return Err(EditorError::Corrupt("not a readable image".into())),
                    None => return Err(EditorError::Unsupported("unsupported file format".into())),
                }
            }
            let max_pixels = limits::max_pixels(self.device_ram_bytes, limits::opening_bytes_per_pixel(&bytes));
            let check_pixels = |width: u64, height: u64| match width.saturating_mul(height) {
                pixels if pixels > max_pixels => {
                    Err(EditorError::TooLarge(format!("image is {width}x{height} ({pixels} pixels), limit is {max_pixels}")))
                }
                _ => Ok(()),
            };
            // The probe below decodes a JPEG XL to learn its size, and gives a raw photo's size after its crop.
            if let Ok(raw) = lightcraft_raw::probe_info(&bytes) {
                check_pixels(raw.width as u64, raw.height as u64)?;
            } else if lightcraft_codecs::sniff(&bytes) == Some(Format::Jxl)
                && let Err(Error::TooLarge(width, height)) = lightcraft_codecs::decode(&bytes, DecodeOptions { max_size: None, max_pixels: 0 })
            {
                check_pixels(width, height)?;
            }
            let probe = lightcraft_engine::files::probe_bytes(name, &bytes).map_err(|why| match lightcraft_raw::probe_info(&bytes) {
                Err(lightcraft_raw::RawError::Unsupported(_)) => EditorError::Unsupported(why),
                _ => EditorError::Corrupt(why),
            })?;
            if probe.preview_only.is_some() {
                return Err(raw_refusal(&bytes));
            }

            check_pixels(probe.width.into(), probe.height.into())?;

            let content_hash =
                probe.content_hash.filter(|h| !h.is_empty()).ok_or_else(|| EditorError::Internal("probe produced no content hash".into()))?;
            let existing = {
                let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
                let removed = self.remove_deleted(&mut files, &mut session);
                let same = session.catalog.photos().find(|p| p.in_library() && p.content_hash.as_deref() == Some(content_hash.as_str()));
                let same = same.map(|p| (PhotoInfo::from_photo(p), p.source.clone()));
                // A deleted photo that would still come back at the next start keeps its copy: nothing new is written over it.
                if same.is_none()
                    && let Err(e) = removed
                {
                    return Err(EditorError::Internal(e.to_string()));
                }
                same
            };
            if let Some((photo, source)) = existing {
                // its copy was lost or cut short: this is the same file, so it comes back with its edits
                if let Source::File { path } = &source
                    && let copy = Path::new(path)
                    && copy.parent() == Some(self.originals_dir.join(&content_hash).as_path())
                    && std::fs::metadata(copy).map_or(true, |m| m.len() != bytes.len() as u64)
                {
                    std::fs::create_dir_all(self.originals_dir.join(&content_hash))?;
                    write_synced(copy, &bytes)?;
                }
                return Ok(ImportResult { photo, already_in_library: true, spots_and_masks_left_out: false });
            }

            // Before anything is recorded: undoing a record leaves a moment in which closing the app would keep it.
            let (_, source) = lightcraft_engine::guard::catch("decode", || lightcraft_engine::files::load_bytes(&bytes, 256))
                .flatten()
                .map_err(EditorError::Corrupt)?;
            // The engine shows a raw photo it cannot decode as the small JPEG inside it, and would export that enlarged.
            if !source.raw && lightcraft_raw::probe(&bytes).is_some() {
                return Err(raw_refusal(&bytes));
            }

            let dest_dir = self.originals_dir.join(&content_hash);
            let dest = dest_dir.join(name);
            let dest_str = dest.to_str().ok_or_else(|| EditorError::InvalidRequest("non-UTF-8 library path".into()))?.to_owned();
            std::fs::create_dir_all(&dest_dir)?;
            let write_result = write_synced(&dest, &bytes);
            drop(bytes);
            if let Err(e) = write_result {
                let _ = std::fs::remove_file(&dest);
                let _ = std::fs::remove_dir(&dest_dir);
                return Err(e.into());
            }

            // The import command reads the whole file while every other call waits for it, unless it is told what is in it.
            let mut probed = lightcraft_engine::files::fs_hooks().1(&dest_str);
            if let Ok(info) = &mut probed {
                // The engine takes it for the capture date of a photo that names none, but this copy was written just now.
                info.file_modified = None;
            }
            let probes: HashMap<String, ProbeInfo> = probed.into_iter().map(|info| (dest_str.clone(), info)).collect();
            let import = json!({"paths": [dest_str], "mode": "add", "onDeleted": "fresh"});
            let undone = |e: EditorError| {
                self.cleanup_failed_import(&dest, &dest_dir);
                match e {
                    // it promises a change that stays, and this one is undone
                    EditorError::NotSaved(why) => EditorError::Internal(why),
                    other => other,
                }
            };
            if !can_be_recorded(&import, probes.clone()).map_err(undone)? {
                return Err(undone(EditorError::Corrupt("the photo's settings hold numbers that cannot be saved".into())));
            }
            let imported = {
                let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
                session.import_probes.extend(probes);
                let saved_selection = session.selection.clone();
                // Saved as one: if the app ended in between, the library would keep the photo with all of them.
                let mut left_out = false;
                let result = session.execute_fn("library.import", |session| {
                    let report = session.execute("library.import", &import)?;
                    if let Some(id) = single_imported_id(&report) {
                        left_out = leave_out_excess(session, PhotoId(id))?;
                    }
                    Ok(report)
                });
                // `library.import` selects the imported photo; keep the caller's selection and any active drag intact.
                session.selection = saved_selection;
                result.map(|report| (report, left_out))
            };
            let (report, spots_and_masks_left_out) = imported.map_err(|e| undone(e.into()))?;
            let Some(photo_id) = single_imported_id(&report) else {
                self.cleanup_failed_import(&dest, &dest_dir);
                return Err(EditorError::Internal(format!("unexpected import report: {report}")));
            };

            // The first render also corrects a raw photo's as-shot white balance, so it comes before the revision is read.
            self.run_render(|session| Ok(session.thumb_job(PhotoId(photo_id), 256))).map_err(undone)?;
            self.settle_geometry(PhotoId(photo_id)).map_err(undone)?;
            let saved = self.session.lock().unwrap_or_else(PoisonError::into_inner).persist();
            saved.map_err(|e| undone(e.into()))?;

            let photo = {
                let session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
                session.catalog.photo(PhotoId(photo_id)).filter(|p| p.in_library()).map(|p| PhotoInfo::from_photo(p))
            };
            let Some(photo) = photo else {
                self.cleanup_failed_import(&dest, &dest_dir);
                return Err(EditorError::Internal(format!("imported photo {photo_id} missing from catalog")));
            };
            Ok(ImportResult { photo, already_in_library: false, spots_and_masks_left_out })
        })
    }
}
