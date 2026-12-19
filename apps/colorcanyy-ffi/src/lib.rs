//! ColorCanyy's bridge: the LightCraft engine as a UniFFI library for the Android app.
#![forbid(unsafe_code)]
#![deny(clippy::unwrap_used, clippy::expect_used, clippy::panic, clippy::unimplemented, clippy::todo, clippy::unreachable)]

#[cfg(feature = "bench")]
mod bench;
mod commands;

use lightcraft_engine::{EngineError, Session, config};
use serde_json::{Map, Value};
use std::path::PathBuf;
use std::sync::{Arc, Mutex, PoisonError};

uniffi::setup_scaffolding!();

/// What went wrong, for the app to choose its own text by. The message is for logs: it is English and can hold file paths.
#[derive(Debug, thiserror::Error, uniffi::Error)]
#[uniffi(flat_error)]
pub enum EditorError {
    /// The app asked for something the bridge or the engine refuses; nothing changed.
    #[error("{0}")]
    InvalidRequest(String),
    /// The edit is applied in memory but could not be written to disk yet.
    #[error("{0}")]
    NotSaved(String),
    /// Another `Editor` still has this library open; close that one first.
    #[error("{0}")]
    LibraryInUse(String),
    #[error("{0}")]
    Internal(String),
}

impl From<EngineError> for EditorError {
    fn from(e: EngineError) -> Self {
        let message = e.to_string();
        match e {
            EngineError::UnknownCommand(_) | EngineError::Disabled(..) | EngineError::BadParams { .. } => Self::InvalidRequest(message),
            EngineError::NotSaved(_) => Self::NotSaved(message),
            EngineError::LibraryInUse(_) => Self::LibraryInUse(message),
            _ => Self::Internal(message),
        }
    }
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
    pub fn open(files_dir: String, memory_budget_bytes: u64) -> Result<Arc<Self>, EditorError> {
        let dir = PathBuf::from(files_dir);
        if !dir.is_absolute() {
            return Err(EditorError::InvalidRequest("files_dir must be an absolute path".into()));
        }
        // The engine keeps its settings under this folder. It can be chosen once per process: reopening the library
        // chooses it again, which the engine refuses and which changes nothing.
        let _ = config::set_profile_root(dir.clone());
        let mut session = Session::new().with_fs().with_system_clock();
        session.set_memory_budget(usize::try_from(memory_budget_bytes).unwrap_or(usize::MAX));
        session.open_library(dir.join("library"), false)?;
        Ok(Arc::new(Self { session: Mutex::new(session) }))
    }

    /// Run one engine command. `params_json` is a JSON object; the answer is JSON.
    pub fn execute(&self, command: String, params_json: String) -> Result<String, EditorError> {
        if !commands::ALLOWED.contains(&command.as_str()) {
            return Err(EditorError::InvalidRequest(format!("the app may not run `{command}`")));
        }
        let params: Map<String, Value> =
            serde_json::from_str(&params_json).map_err(|e| EditorError::InvalidRequest(format!("parameters of `{command}`: {e}")))?;
        let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
        Ok(session.execute(&command, &Value::Object(params))?.to_string())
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
mod tests;
