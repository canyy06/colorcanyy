//! The sliders of a photo: their ranges, the values it was added with and the ones it has now.
//!
//! White balance is the one adjustment whose scale depends on the photo. The engine keeps it in kelvin for all of them;
//! a photo that is not developed from raw data has no known kelvin, so its sliders go from -100 to 100, as on the
//! desktop. The bridge changes the values on the way in and out, so the app uses what [`Editor::controls`] says.

use crate::{Editor, EditorError, catch, check_photo};
use lightcraft_engine::Session;
use lightcraft_engine::catalog::{Photo, PhotoId};
use lightcraft_engine::develop::controls::{CONTROLS, ControlSpec, get};
use lightcraft_engine::develop::{DevelopSettings, WbMode};
use lightcraft_engine::pipeline::local::effective_wb;
use serde_json::{Map, Value, json};
use std::sync::PoisonError;

/// One slider of one photo.
#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct ControlInfo {
    pub id: String,
    pub min: f64,
    pub max: f64,
    /// What the photo was added with; setting it brings that look back.
    pub default_value: f64,
    pub step: f64,
    pub decimals: u32,
    pub value: f64,
    /// How the slider's track is drawn: "plain", "centered", "temp", "tint", "gradient", "hue", "sat", "lum" or "rainbow".
    pub track_kind: String,
    /// The colour band of a "hue", "sat" or "lum" track, 0 otherwise.
    pub track_band: u32,
}

const TEMP: &str = "wb.temp";
const TINT: &str = "wb.tint";

/// The end of both white balance sliders of a photo without a kelvin scale.
const RELATIVE_END: f64 = 100.0;
/// The kelvin that means "as shot" on such a photo, in mireds.
const RELATIVE_ZERO: f64 = 1e6 / 6500.0;
const MIREDS_PER_STEP: f64 = 0.8;

fn relative_to_kelvin(value: f64) -> f64 {
    1e6 / (RELATIVE_ZERO - value.clamp(-RELATIVE_END, RELATIVE_END) * MIREDS_PER_STEP)
}

fn kelvin_to_relative(kelvin: f64) -> f64 {
    let value = (RELATIVE_ZERO - 1e6 / kelvin) / MIREDS_PER_STEP;
    // the way back leaves a rest far below what a slider can be set to
    (value.clamp(-RELATIVE_END, RELATIVE_END) * 1e6).round() / 1e6
}

/// A photo's white balance as its two sliders show it.
struct WhiteBalance {
    relative: bool,
    /// Whether the photo was added with the white balance it was shot with.
    added_as_shot: bool,
    added: (f64, f64),
    now: (f64, f64),
}

impl WhiteBalance {
    fn of(session: &Session, photo: &Photo, added: &DevelopSettings) -> Self {
        let info = session.source_info(photo.id);
        let relative = !info.raw || info.relative_wb;
        let shown = |settings: &DevelopSettings| {
            let (temp, tint) = effective_wb(&info, settings);
            if relative { (kelvin_to_relative(temp), tint.clamp(-RELATIVE_END, RELATIVE_END)) } else { (within(TEMP, temp), within(TINT, tint)) }
        };
        Self { relative, added_as_shot: added.wb.mode == WbMode::AsShot, added: shown(added), now: shown(&photo.develop) }
    }
}

fn spec(id: &str) -> Option<&'static ControlSpec> {
    CONTROLS.iter().find(|c| c.id == id)
}

fn within(id: &str, value: f64) -> f64 {
    spec(id).map_or(value, |c| value.clamp(c.min, c.max))
}

fn controls_of(session: &Session, photo: &Photo) -> Vec<ControlInfo> {
    let added = photo.import_defaults();
    let wb = WhiteBalance::of(session, photo, &added);
    let info = |c: &ControlSpec| {
        let (default_value, value) = match c.id {
            TEMP => (wb.added.0, wb.now.0),
            TINT => (wb.added.1, wb.now.1),
            id => (get(&added, id).unwrap_or(c.default), get(&photo.develop, id).unwrap_or(c.default)),
        };
        let (min, max, step) = if wb.relative && matches!(c.id, TEMP | TINT) { (-RELATIVE_END, RELATIVE_END, 1.0) } else { (c.min, c.max, c.step) };
        let track = serde_json::to_value(c.track).unwrap_or_default();
        ControlInfo {
            id: c.id.into(),
            min,
            max,
            default_value,
            step,
            decimals: u32::from(c.decimals),
            value,
            track_kind: track["kind"].as_str().unwrap_or("plain").into(),
            track_band: track["band"].as_u64().and_then(|band| u32::try_from(band).ok()).unwrap_or(0),
        }
    };
    CONTROLS.iter().map(info).collect()
}

/// Put the numbers of [`Editor::controls`] into the answer of `develop.controls`, which the app still reads its sliders
/// from: what it sends back is on that scale.
// shortcut: goes away with `develop.controls` once the app calls `controls`.
pub(crate) fn show_in_answer(session: &Session, answer: &mut Value) {
    let Some(photo) = session.active().and_then(|id| session.catalog.photo(id)) else { return };
    let controls = controls_of(session, photo);
    for entry in answer.as_array_mut().into_iter().flatten() {
        if let Some(c) = controls.iter().find(|c| entry["id"] == c.id.as_str()) {
            (entry["min"], entry["max"], entry["step"]) = (json!(c.min), json!(c.max), json!(c.step));
            (entry["default"], entry["value"]) = (json!(c.default_value), json!(c.value));
        }
    }
}

/// `develop.set` and `develop.resetControl` for the active photo as the engine takes them: white balance in kelvin, and
/// a reset to what the photo was added with instead of the slider's fixed default. Other commands, and parameters the
/// engine refuses, stay as they are.
pub(crate) fn for_engine(session: &Session, command: String, mut params: Map<String, Value>) -> (String, Map<String, Value>) {
    let is_reset = command == "develop.resetControl";
    if !is_reset && command != "develop.set" {
        return (command, params);
    }
    let Some(photo) = session.active().and_then(|id| session.catalog.photo(id)) else { return (command, params) };
    let mut values = Map::new();
    if let Some(id) = params.get("control").and_then(Value::as_str) {
        let value = if is_reset {
            controls_of(session, photo).into_iter().find(|c| c.id == id).map(|c| json!(c.default_value))
        } else {
            params.get("value").filter(|v| v.is_number()).cloned()
        };
        values.extend(value.map(|v| (id.to_owned(), v)));
    }
    if !is_reset && let Some(more) = params.get("values").and_then(Value::as_object) {
        values.extend(more.clone());
    }
    let number = |id| values.get(id).and_then(Value::as_f64);
    let (temp, tint) = (number(TEMP), number(TINT));
    if temp.is_some() || tint.is_some() {
        let wb = WhiteBalance::of(session, photo, &photo.import_defaults());
        // As shot is more than its numbers: it holds where they are past the sliders' ends, and is no edit.
        let as_added = (temp.unwrap_or(wb.now.0), tint.unwrap_or(wb.now.1)) == wb.added;
        if as_added && wb.added_as_shot && values.keys().all(|id| id == TEMP || id == TINT) {
            let mut as_shot = Map::from_iter([("mode".to_owned(), json!("asShot"))]);
            as_shot.extend(params.remove_entry("interaction"));
            return ("develop.wb".into(), as_shot);
        }
        if wb.relative {
            values.extend(temp.map(|v| (TEMP.to_owned(), json!(relative_to_kelvin(v)))));
            values.extend(tint.map(|v| (TINT.to_owned(), json!(v.clamp(-RELATIVE_END, RELATIVE_END)))));
        }
    } else if !is_reset || values.is_empty() {
        return (command, params);
    }
    params.remove("control");
    params.remove("value");
    params.insert("values".into(), Value::Object(values));
    ("develop.set".into(), params)
}

#[uniffi::export]
impl Editor {
    /// Every slider with its range for this photo, the value it was added with and the one it has now. Selects nothing
    /// and leaves a running drag alone.
    pub fn controls(&self, photo_id: u64) -> Result<Vec<ControlInfo>, EditorError> {
        catch("Editor::controls", || {
            let session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            check_photo(&session, photo_id)?;
            Ok(session.catalog.photo(PhotoId(photo_id)).map(|p| controls_of(&session, p)).unwrap_or_default())
        })
    }
}
