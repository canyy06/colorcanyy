//! Permanent deletion of library photos and their copies under `Originals`.

use crate::{Editor, EditorError, catch};
use lightcraft_engine::catalog::{PhotoId, Source};
use serde_json::json;
use std::collections::HashSet;
use std::path::PathBuf;
use std::sync::PoisonError;

#[uniffi::export]
impl Editor {
    /// Permanently delete the named photos and their copies under `Originals`.
    pub fn delete_photos(&self, photo_ids: Vec<u64>) -> Result<(), EditorError> {
        catch("Editor::delete_photos", || {
            if photo_ids.is_empty() {
                return Ok(());
            }
            let _files = self.files.lock().unwrap_or_else(PoisonError::into_inner);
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

            session.execute("photo.deletePermanently", &json!({ "ids": ids }))?;

            let Ok(originals) = std::fs::canonicalize(&self.originals_dir) else {
                return Ok(());
            };
            let candidates: HashSet<PathBuf> =
                paths.into_iter().filter_map(|p| std::fs::canonicalize(&p).ok()).filter(|c| *c != originals && c.starts_with(&originals)).collect();
            if candidates.is_empty() {
                return Ok(());
            }

            // Check every remaining catalog record (including trashed and local ones) before removing any file.
            let still_used: HashSet<PathBuf> = session
                .catalog
                .photos()
                .filter_map(|p| match &p.source {
                    Source::File { path } => std::fs::canonicalize(path).ok(),
                    Source::Demo { .. } => None,
                })
                .collect();

            // The log has a thread of its own: the records leave the disk before their files do, or closing the app now
            // would bring them back without one.
            session.flush_log()?;
            for canonical in candidates {
                if still_used.contains(&canonical) {
                    continue;
                }
                if std::fs::remove_file(&canonical).is_ok()
                    && let Some(parent) = canonical.parent()
                    && parent != originals.as_path()
                {
                    let _ = std::fs::remove_dir(parent);
                }
            }
            Ok(())
        })
    }
}
