//! ColorCanyy's bridge: the LightCraft engine as a UniFFI library for the Android app.
#![forbid(unsafe_code)]
#![deny(clippy::unwrap_used, clippy::expect_used, clippy::panic, clippy::unimplemented, clippy::todo, clippy::unreachable)]

mod albums;
#[cfg(feature = "bench")]
mod bench;
mod commands;
mod controls;
mod delete;
mod digital;
mod error;
mod export;
mod import;
mod limits;
mod paste;
mod photos;
mod points;
mod presets;
mod preview;
mod region;
mod spots;
mod stamp;

pub use albums::AlbumInfo;
use commands::Needs;
pub use controls::ControlInfo;
pub use error::EditorError;
pub use export::{ExportFormat, ExportListener, ExportMetadata, ExportSettings, ExportStage, ExportedFile};
pub use import::ImportResult;
use lightcraft_engine::catalog::PhotoId;
use lightcraft_engine::{Session, config};
pub use photos::PhotoInfo;
pub use points::{ImagePoint, PointSpace};
pub use presets::{PresetAmount, PresetImportResult, PresetInfo};
pub use preview::{PixelImage, PreviewRequest};
pub use region::{RegionImage, RegionRequest};
use serde_json::{Map, Value, json};
pub use stamp::{DateStamp, StampCorner, StampFont};
use std::collections::HashSet;
use std::path::PathBuf;
use std::sync::atomic::AtomicU64;
use std::sync::{Arc, Mutex, PoisonError};

uniffi::setup_scaffolding!();

fn catch<T>(what: &str, f: impl FnOnce() -> Result<T, EditorError>) -> Result<T, EditorError> {
    lightcraft_engine::guard::catch(what, f).unwrap_or_else(|e| Err(EditorError::Internal(e)))
}

fn check_photo(session: &Session, id: u64) -> Result<(), EditorError> {
    if session.catalog.photo(PhotoId(id)).is_some_and(|p| p.in_library()) {
        Ok(())
    } else {
        Err(EditorError::InvalidRequest(format!("no such photo {id}")))
    }
}

/// The engine keeps a preset it could not write for its next try, but does not say so.
fn unsaved(session: &Session) -> Result<(), EditorError> {
    session.unsaved().map_or(Ok(()), |(_, why)| Err(EditorError::NotSaved(why.into())))
}

fn select_one(session: &mut Session, id: u64) -> Result<(), EditorError> {
    check_photo(session, id)?;
    let target = PhotoId(id);
    // `library.select` ends a running slider drag, so skip it when the target is already the sole active selection.
    if session.active() != Some(target) || session.selected().as_slice() != [target] {
        session.execute("library.select", &json!({ "ids": [id] }))?;
    }
    Ok(())
}

/// The photos `ids` names, each of them checked to be in the library; empty when the call names none.
fn named_photos(session: &Session, params: &Map<String, Value>, command: &str) -> Result<Vec<u64>, EditorError> {
    let invalid = || EditorError::InvalidRequest(format!("`{command}`: `ids` must be photo ids"));
    let list = match params.get("ids") {
        None | Some(Value::Null) => return Ok(Vec::new()),
        Some(value) => value.as_array().ok_or_else(invalid)?,
    };
    list.iter()
        .map(|v| {
            let id = v.as_u64().ok_or_else(invalid)?;
            check_photo(session, id)?;
            Ok(id)
        })
        .collect()
}

/// The engine's version (the workspace's crates share one; a test compares it with the engine's own).
#[uniffi::export]
pub fn engine_version() -> String {
    env!("CARGO_PKG_VERSION").into()
}

/// One open photo library.
#[derive(uniffi::Object)]
pub struct Editor {
    session: Mutex<Session>,
    device_ram_bytes: u64,
    originals_dir: PathBuf,
    /// Held by whatever adds or removes files under `originals_dir`, so that one's cleanup cannot take another's file.
    /// Inside: the copies of deleted photos whose records could not leave the disk yet.
    files: Mutex<HashSet<PathBuf>>,
    /// Held for the length of an export: two at once would not fit in memory.
    exports: Mutex<()>,
    /// Held while a zoomed region renders, for the same reason.
    regions: Mutex<()>,
    /// How often the memory was trimmed, for a render that ends after one that began while it ran.
    trims: AtomicU64,
}

#[uniffi::export]
impl Editor {
    /// Open the library in the app's private `files_dir`, creating it the first time.
    #[uniffi::constructor]
    pub fn open(files_dir: String, device_ram_bytes: u64) -> Result<Arc<Self>, EditorError> {
        catch("Editor::open", || {
            let dir = PathBuf::from(files_dir);
            if !dir.is_absolute() {
                return Err(EditorError::InvalidRequest("files_dir must be an absolute path".into()));
            }
            // The engine keeps its settings under this folder. It can be chosen once per process: reopening the library
            // chooses it again, which the engine refuses and which changes nothing.
            let _ = config::set_profile_root(dir.clone());
            let mut session = Session::new().with_fs().with_system_clock();
            session.set_memory_budget(limits::memory_budget(device_ram_bytes));
            // before the library opens: it keeps which of the built-in ones are favorites
            session.presets.extend(digital::presets());
            let library_dir = dir.join("library");
            // the app was closed, or the disk was full, before a delete was done
            let has_traces = delete::has_traces(&library_dir);
            session.open_library(library_dir.clone(), false)?;
            // A GPU driver crash cannot be caught; disable the GPU before any render can happen.
            lightcraft_engine::gpu::set_enabled(false);
            // Setting it writes the preferences: only when it changes, so that a full disk does not stop the next start.
            if session.cache_mb != limits::DISK_CACHE_MB {
                session.set_cache_mb(limits::DISK_CACHE_MB)?;
            }
            if has_traces {
                delete::remove_traces(&mut session);
            }
            Ok(Arc::new(Self {
                session: Mutex::new(session),
                device_ram_bytes,
                originals_dir: library_dir.join("Originals"),
                files: Mutex::default(),
                exports: Mutex::new(()),
                regions: Mutex::new(()),
                trims: AtomicU64::new(0),
            }))
        })
    }

    /// Run one engine command. `params_json` is a JSON object; the answer is JSON.
    pub fn execute(&self, photo_id: Option<u64>, command: String, params_json: String) -> Result<String, EditorError> {
        catch("Editor::execute", || {
            let needs = commands::lookup(&command).ok_or_else(|| EditorError::InvalidRequest(format!("the app may not run `{command}`")))?;
            let mut params: Map<String, Value> =
                serde_json::from_str(&params_json).map_err(|e| EditorError::InvalidRequest(format!("parameters of `{command}`: {e}")))?;
            // `album.create` would take whatever an earlier call happened to leave selected.
            if params.contains_key("addSelected") {
                return Err(EditorError::InvalidRequest(format!("`{command}`: name the photos in `ids`")));
            }
            if params.contains_key("id") && !commands::TAKES_ID.contains(&command.as_str()) {
                return Err(EditorError::InvalidRequest(format!("`{command}`: name the photo with the photo id, not `id`")));
            }
            if photo_id.is_some() && params.contains_key("ids") {
                return Err(EditorError::InvalidRequest(format!("`{command}`: give either a photo id or `ids`")));
            }
            if matches!(command.as_str(), "album.create" | "album.rename" | "mask.add" | "mask.rename" | "preset.create" | "preset.rename") {
                for key in ["name", "group"] {
                    if let Some(Value::String(name)) = params.get_mut(key) {
                        *name = commands::clean_name(name)?;
                    }
                }
            }
            // The engine would take them for albums, and the check of `ids` below for photos.
            if command == "album.delete" && params.contains_key("ids") {
                return Err(EditorError::InvalidRequest(format!("`{command}`: name one album in `id`")));
            }
            // These masks need a model the app does not ship; the engine would only fail with a plain message.
            if command.starts_with("mask.") && matches!(params.get("kind").and_then(Value::as_str), Some("object" | "prompt")) {
                return Err(EditorError::Unsupported(format!("`{command}`: the app has no model for this kind of mask")));
            }
            let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            if command.starts_with("album.") && commands::TAKES_ID.contains(&command.as_str()) {
                let id = params.get("id").and_then(Value::as_u64);
                albums::check_album(&session, id.ok_or_else(|| EditorError::InvalidRequest(format!("`{command}`: `id` must be an album id")))?)?;
            }
            let ids = named_photos(&session, &params, &command)?;
            let selected = match photo_id {
                Some(id) => select_one(&mut session, id),
                None => match needs {
                    Needs::Photo => return Err(EditorError::InvalidRequest(format!("`{command}` requires a photo id"))),
                    Needs::Photos => {
                        let first =
                            *ids.first().ok_or_else(|| EditorError::InvalidRequest(format!("`{command}` requires a photo id or non-empty `ids`")))?;
                        // Some engine commands refuse to run without a selection even when `ids` are given.
                        if session.selected().is_empty() { select_one(&mut session, first) } else { Ok(()) }
                    }
                    Needs::Nothing => Ok(()),
                },
            };
            // A running drag is a step of its own: it ends first, so that it is the step undone.
            let is_history_step = matches!(command.as_str(), "history.previous" | "history.next");
            let selected = match selected {
                Ok(()) if is_history_step => session.execute("develop.endInteraction", &json!({})).map(|_| ()).map_err(EditorError::from),
                other => other,
            };
            // Selecting ends a running drag. When that edit cannot be written the photo is selected all the same, so the
            // command runs, and the app hears of the unsaved edit after it.
            let drag_unsaved = match selected {
                Err(EditorError::NotSaved(_)) => true,
                other => {
                    other?;
                    false
                }
            };
            let changed =
                if command == "develop.paste" { paste::changed_by_paste(&session, &photo_id.map_or(ids, |id| vec![id]), &params) } else { None };
            let nothing_to_paste = changed.as_ref().is_some_and(Vec::is_empty);
            if let Some(changed) = changed {
                params.insert("ids".into(), json!(changed));
            }
            let (command, params) = controls::for_engine(&session, command, params);
            let (command, params) = spots::for_engine(&mut session, command, params);
            let mut answer = if nothing_to_paste {
                json!({ "changed": 0 })
            } else if is_history_step && !commands::has_step(&session, &command) {
                Value::Null
            } else {
                session.execute(&command, &Value::Object(params))?
            };
            if command == "develop.controls" {
                controls::show_in_answer(&session, &mut answer);
            }
            if drag_unsaved {
                session.persist()?;
            }
            if command.starts_with("preset.") {
                unsaved(&session)?;
            }
            // busy means that an import or a delete runs, which does the same
            if let Ok(mut files) = self.files.try_lock() {
                let _ = self.remove_deleted(&mut files, &mut session);
            }
            Ok(answer.to_string())
        })
    }
}

impl Drop for Editor {
    /// Closing saves what the engine writes only then: an unfinished slider drag, edits waiting for the disk, the sort order.
    fn drop(&mut self) {
        // nobody is left to tell, and what was saved before stays as it is
        let mut files = std::mem::take(self.files.get_mut().unwrap_or_else(PoisonError::into_inner));
        let _ = self.remove_deleted(&mut files, &mut self.session.lock().unwrap_or_else(PoisonError::into_inner));
        let _ = self.session.get_mut().unwrap_or_else(PoisonError::into_inner).close_library();
    }
}

#[cfg(test)]
mod albums_tests;
#[cfg(test)]
mod controls_tests;
#[cfg(test)]
mod curve_tests;
#[cfg(test)]
mod delete_security_tests;
#[cfg(test)]
mod digital_tests;
#[cfg(test)]
mod export_security_tests;
#[cfg(test)]
mod history_tests;
#[cfg(test)]
mod import_security_tests;
#[cfg(test)]
mod import_tests;
#[cfg(test)]
mod masks_tests;
#[cfg(test)]
mod not_saved_tests;
#[cfg(test)]
mod points_tests;
#[cfg(test)]
mod preset_import_security_tests;
#[cfg(test)]
mod presets_tests;
#[cfg(test)]
mod preview_limit_tests;
#[cfg(test)]
mod preview_tests;
#[cfg(test)]
mod region_tests;
#[cfg(test)]
mod security_tests;
#[cfg(test)]
mod spots_tests;
#[cfg(test)]
mod stamp_tests;
#[cfg(test)]
mod tests;
