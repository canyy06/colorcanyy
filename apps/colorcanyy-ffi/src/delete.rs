//! Permanent deletion of library photos and their copies under `Originals`.

use crate::{Editor, EditorError, catch};
use lightcraft_engine::Session;
use lightcraft_engine::catalog::{PhotoId, Source};
use serde_json::json;
use std::collections::HashSet;
use std::path::PathBuf;
use std::sync::PoisonError;

impl Editor {
    /// Remove the `waiting` copies of deleted photos, once their records have left the disk; until then they keep waiting.
    pub(crate) fn remove_deleted(&self, waiting: &mut HashSet<PathBuf>, session: &mut Session) -> Result<(), EditorError> {
        if waiting.is_empty() {
            return Ok(());
        }
        // The log has a thread of its own: the records leave the disk before their files do, or closing the app now
        // would bring them back without one.
        session.persist()?;
        // What the log's thread could not write it holds and tries again: that is unsaved, not failed.
        session.flush_log().map_err(|e| EditorError::NotSaved(e.to_string()))?;
        // Check every remaining catalog record (including trashed and local ones) before removing any file.
        let still_used: HashSet<PathBuf> = session
            .catalog
            .photos()
            .filter_map(|p| match &p.source {
                Source::File { path } => std::fs::canonicalize(path).ok(),
                Source::Demo { .. } => None,
            })
            .collect();
        let originals = std::fs::canonicalize(&self.originals_dir).ok();
        for canonical in waiting.drain() {
            if !still_used.contains(&canonical)
                && std::fs::remove_file(&canonical).is_ok()
                && let Some(parent) = canonical.parent()
                && Some(parent) != originals.as_deref()
            {
                let _ = std::fs::remove_dir(parent);
            }
        }
        Ok(())
    }
}

#[uniffi::export]
impl Editor {
    /// Permanently delete the named photos and their copies under `Originals`.
    pub fn delete_photos(&self, photo_ids: Vec<u64>) -> Result<(), EditorError> {
        catch("Editor::delete_photos", || {
            if photo_ids.is_empty() {
                return Ok(());
            }
            let mut files = self.files.lock().unwrap_or_else(PoisonError::into_inner);
            let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);

            let mut seen = HashSet::with_capacity(photo_ids.len());
            let mut ids = Vec::with_capacity(photo_ids.len());
            let mut paths = Vec::new();
            for id in photo_ids {
                let Some(photo) = session.catalog.photo(PhotoId(id)).filter(|p| p.in_library()) else {
                    return Err(EditorError::InvalidRequest(format!("no such photo {id}")));
                };
                if seen.insert(id) {
                    ids.push(id);
                    if let Source::File { path } = &photo.source {
                        paths.push(PathBuf::from(path));
                    }
                }
            }

            let deleted = session.execute("photo.deletePermanently", &json!({ "ids": ids })).map_err(EditorError::from);
            if !matches!(deleted, Ok(_) | Err(EditorError::NotSaved(_))) {
                return deleted.map(|_| ());
            }
            if let Ok(originals) = std::fs::canonicalize(&self.originals_dir) {
                files.extend(paths.iter().filter_map(|p| std::fs::canonicalize(p).ok()).filter(|c| *c != originals && c.starts_with(&originals)));
            }
            deleted?;
            self.remove_deleted(&mut files, &mut session)
        })
    }
}
