//! ColorCanyy's bridge: the LightCraft engine as a UniFFI library for the Android app.
#![forbid(unsafe_code)]
#![deny(clippy::unwrap_used, clippy::expect_used, clippy::panic, clippy::unimplemented, clippy::todo, clippy::unreachable)]

#[cfg(feature = "bench")]
mod bench;
mod commands;
mod error;
mod limits;

use commands::Needs;
pub use error::EditorError;
use lightcraft_engine::catalog::PhotoId;
use lightcraft_engine::{Session, config};
use serde_json::{Map, Value, json};
use std::path::PathBuf;
use std::sync::{Arc, Mutex, PoisonError};

uniffi::setup_scaffolding!();

fn catch<T>(what: &str, f: impl FnOnce() -> Result<T, EditorError>) -> Result<T, EditorError> {
    lightcraft_engine::guard::catch(what, f).unwrap_or_else(|e| Err(EditorError::Internal(e)))
}

fn select_one(session: &mut Session, id: u64) -> Result<(), EditorError> {
    let target = PhotoId(id);
    if !session.catalog.photo(target).is_some_and(|p| !p.deleted) {
        return Err(EditorError::InvalidRequest(format!("no such photo {id}")));
    }
    // `library.select` ends a running slider drag, so skip it when the target is already the sole active selection.
    if session.active() != Some(target) || session.selected().as_slice() != [target] {
        session.execute("library.select", &json!({ "ids": [id] }))?;
    }
    Ok(())
}

fn explicit_photo_ids(params: &Map<String, Value>, command: &str) -> Result<Vec<u64>, EditorError> {
    let list = params
        .get("ids")
        .and_then(Value::as_array)
        .ok_or_else(|| EditorError::InvalidRequest(format!("`{command}` requires a photo id or non-empty `ids`")))?;
    if list.is_empty() {
        return Err(EditorError::InvalidRequest(format!("`{command}` requires a photo id or non-empty `ids`")));
    }
    list.iter().map(|v| v.as_u64().ok_or_else(|| EditorError::InvalidRequest(format!("`{command}`: `ids` must be unsigned integers")))).collect()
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
            session.open_library(dir.join("library"), false)?;
            // A GPU driver crash cannot be caught; disable the GPU before any render can happen.
            lightcraft_engine::gpu::set_enabled(false);
            session.set_cache_mb(limits::DISK_CACHE_MB)?;
            Ok(Arc::new(Self { session: Mutex::new(session) }))
        })
    }

    /// Run one engine command. `params_json` is a JSON object; the answer is JSON.
    pub fn execute(&self, photo_id: Option<u64>, command: String, params_json: String) -> Result<String, EditorError> {
        catch("Editor::execute", || {
            let needs = commands::lookup(&command).ok_or_else(|| EditorError::InvalidRequest(format!("the app may not run `{command}`")))?;
            let params: Map<String, Value> =
                serde_json::from_str(&params_json).map_err(|e| EditorError::InvalidRequest(format!("parameters of `{command}`: {e}")))?;
            let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            match photo_id {
                Some(id) => select_one(&mut session, id)?,
                None => match needs {
                    Needs::Photo => return Err(EditorError::InvalidRequest(format!("`{command}` requires a photo id"))),
                    Needs::Photos => {
                        let ids = explicit_photo_ids(&params, &command)?;
                        // Some engine commands refuse to run without a selection even when `ids` are given.
                        if session.selected().is_empty()
                            && let Some(&first) = ids.first()
                        {
                            select_one(&mut session, first)?;
                        }
                    }
                    Needs::Nothing => {}
                },
            }
            Ok(session.execute(&command, &Value::Object(params))?.to_string())
        })
    }
}

impl Drop for Editor {
    /// Closing saves what the engine writes only then: an unfinished slider drag, edits waiting for the disk, the sort order.
    fn drop(&mut self) {
        // nobody is left to tell, and what was saved before stays as it is
        let _ = self.session.get_mut().unwrap_or_else(PoisonError::into_inner).close_library();
    }
}

#[cfg(test)]
mod security_tests;
#[cfg(test)]
mod tests;
