//! Permanent deletion of library photos, their copies under `Originals` and what else the library keeps of them.

use crate::{Editor, EditorError, catch};
use lightcraft_engine::Session;
use lightcraft_engine::catalog::journal::LOG;
use lightcraft_engine::catalog::{PhotoId, Source};
use serde_json::json;
use std::collections::HashSet;
use std::path::{Path, PathBuf};
use std::sync::PoisonError;

/// The size of the pictures in the app's library. Others are drawn again when they are asked for.
const LIBRARY_THUMBNAIL: usize = 512;

/// Whether the log still holds the removal of a photo, and with it the records from before.
pub(crate) fn has_traces(library: &Path) -> bool {
    const REMOVAL: &[u8] = br#""op":"removePhoto""#;
    std::fs::read(library.join(LOG)).is_ok_and(|log| log.windows(REMOVAL.len()).any(|at| at == REMOVAL))
}

/// Remove what the library keeps of deleted photos besides their copies: small pictures, and the records in the log
/// (file name, edits, location). The log comes last: until it is compacted, the next start finds the removal in it and
/// does this again, so nothing here has to be reported.
pub(crate) fn remove_traces(session: &mut Session) {
    if let Some(thumbs) = session.media.rendered.disk().map(|disk| disk.dir().to_path_buf()) {
        // The pictures are named after content and settings, not after photos: only what the remaining photos show in
        // the library and the editor stays.
        let ids: Vec<PhotoId> = session.catalog.photos().map(|p| p.id).collect();
        let mut kept = HashSet::new();
        for id in ids {
            let in_library = session.thumb_job(id, LIBRARY_THUMBNAIL).and_then(|job| job.cache);
            let in_editor = session.loupe_job(id, 1, 1, true).and_then(|job| job.view_cache);
            kept.extend([in_library, in_editor].into_iter().flatten().map(|(_, key)| key.to_string()));
        }
        // A render that still runs holds the cache this replaces, and can no longer write a deleted photo's picture.
        let bytes = session.cache_bytes();
        session.media.attach_disk_cache(&thumbs, bytes, None);
        let shards = std::fs::read_dir(&thumbs).into_iter().flatten().flatten().filter(|e| e.file_type().is_ok_and(|t| t.is_dir()));
        for file in shards.filter_map(|shard| std::fs::read_dir(shard.path()).ok()).flatten().flatten() {
            let path = file.path();
            if !path.file_stem().and_then(|stem| stem.to_str()).is_some_and(|key| kept.contains(key)) {
                let _ = std::fs::remove_file(path);
            }
        }
    }
    let _ = session.compact_library();
}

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
        remove_traces(session);
        Ok(())
    }
}

#[uniffi::export]
impl Editor {
    /// Permanently delete the named photos, their copies under `Originals`, their small pictures and their records.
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
