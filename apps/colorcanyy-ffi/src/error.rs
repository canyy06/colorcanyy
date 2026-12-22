//! Errors returned across the UniFFI bridge.

use lightcraft_engine::EngineError;
use std::io::ErrorKind;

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
    Unsupported(String),
    #[error("{0}")]
    TooLarge(String),
    #[error("{0}")]
    Corrupt(String),
    #[error("{0}")]
    OutOfMemory(String),
    #[error("{0}")]
    StorageFull(String),
    #[error("{0}")]
    Cancelled(String),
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
            EngineError::Cancelled(_) => Self::Cancelled(message),
            _ => Self::Internal(message),
        }
    }
}

impl From<std::io::Error> for EditorError {
    fn from(e: std::io::Error) -> Self {
        let message = e.to_string();
        match e.kind() {
            ErrorKind::StorageFull | ErrorKind::QuotaExceeded => Self::StorageFull(message),
            _ => Self::Internal(message),
        }
    }
}
