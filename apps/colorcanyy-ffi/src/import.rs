//! Validated, self-cleaning photo import into the library's `Originals` folder.

use crate::{Editor, EditorError, PhotoInfo, catch, limits};
use lightcraft_codecs::{DecodeOptions, Error, Format};
use lightcraft_engine::catalog::{PhotoId, Source};
use serde_json::{Value, json};
use std::io::Read;
use std::path::{Component, Path};
use std::sync::PoisonError;

/// Outcome of importing one photo.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct ImportResult {
    pub photo: PhotoInfo,
    pub already_in_library: bool,
}

fn has_image_extension(path: &Path) -> bool {
    let extension = path.extension().and_then(|e| e.to_str()).unwrap_or_default();
    ["jpg", "jpeg", "png", "webp", "tif", "tiff"].iter().any(|known| extension.eq_ignore_ascii_case(known))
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

impl Editor {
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
            let _files = self.files.lock().unwrap_or_else(PoisonError::into_inner);
            // `Path::file_name` strips trailing slashes, so reject them on the raw string first.
            if path.ends_with('/') || path.ends_with('\\') {
                return Err(EditorError::InvalidRequest("import path must name a file".into()));
            }
            let src = Path::new(&path);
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

            let max_bytes = limits::max_file_bytes(self.device_ram_bytes);
            if meta.len() > max_bytes {
                return Err(EditorError::TooLarge(format!("file is {} bytes, limit is {max_bytes}", meta.len())));
            }

            let mut bytes = Vec::new();
            std::fs::File::open(src)?.take(max_bytes + 1).read_to_end(&mut bytes)?;
            if bytes.len() as u64 > max_bytes {
                return Err(EditorError::TooLarge(format!("file is over {max_bytes} bytes")));
            }

            if lightcraft_raw::probe(&bytes).is_none() {
                match lightcraft_codecs::sniff(&bytes) {
                    Some(fmt) if fmt.not_decodable().is_none() => {}
                    Some(fmt) => return Err(EditorError::Unsupported(format!("{fmt:?} is not supported"))),
                    // A file named as a photo we open, that holds none, is damaged rather than of another kind.
                    None if has_image_extension(src) => return Err(EditorError::Corrupt("not a readable image".into())),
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
            if let Some(why) = probe.preview_only {
                return Err(EditorError::Unsupported(why));
            }

            check_pixels(probe.width.into(), probe.height.into())?;

            let content_hash =
                probe.content_hash.filter(|h| !h.is_empty()).ok_or_else(|| EditorError::Internal("probe produced no content hash".into()))?;
            {
                let session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
                if let Some(existing) = session.catalog.photos().find(|p| p.in_library() && p.content_hash.as_deref() == Some(content_hash.as_str()))
                {
                    return Ok(ImportResult { photo: PhotoInfo::from_photo(existing), already_in_library: true });
                }
            }

            // Before anything is recorded: undoing a record leaves a moment in which closing the app would keep it.
            lightcraft_engine::guard::catch("decode", || lightcraft_engine::files::load_bytes(&bytes, 256))
                .flatten()
                .map_err(EditorError::Corrupt)?;

            let dest_dir = self.originals_dir.join(&content_hash);
            let dest = dest_dir.join(name);
            let dest_str = dest.to_str().ok_or_else(|| EditorError::InvalidRequest("non-UTF-8 library path".into()))?.to_owned();
            std::fs::create_dir_all(&dest_dir)?;
            let write_result = std::fs::write(&dest, &bytes);
            drop(bytes);
            if let Err(e) = write_result {
                let _ = std::fs::remove_file(&dest);
                let _ = std::fs::remove_dir(&dest_dir);
                return Err(e.into());
            }

            let report = {
                let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
                let saved_selection = session.selection.clone();
                let result = session.execute(
                    "library.import",
                    &json!({
                        "paths": [dest_str],
                        "mode": "add",
                        "onDeleted": "fresh",
                    }),
                );
                // `library.import` selects the imported photo; keep the caller's selection and any active drag intact.
                session.selection = saved_selection;
                result
            };
            let report = match report {
                Ok(report) => report,
                Err(e) => {
                    let err = match EditorError::from(e) {
                        // it promises a change that stays, and this one is undone
                        EditorError::NotSaved(why) => EditorError::Internal(why),
                        other => other,
                    };
                    self.cleanup_failed_import(&dest, &dest_dir);
                    return Err(err);
                }
            };
            let Some(photo_id) = single_imported_id(&report) else {
                self.cleanup_failed_import(&dest, &dest_dir);
                return Err(EditorError::Internal(format!("unexpected import report: {report}")));
            };

            // The first render also corrects a raw photo's as-shot white balance, so it comes before the revision is read.
            if let Err(e) = self.run_render(|session| Ok(session.thumb_job(PhotoId(photo_id), 256))) {
                self.cleanup_failed_import(&dest, &dest_dir);
                return Err(e);
            }

            let photo = {
                let session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
                session.catalog.photo(PhotoId(photo_id)).filter(|p| p.in_library()).map(|p| PhotoInfo::from_photo(p))
            };
            let Some(photo) = photo else {
                self.cleanup_failed_import(&dest, &dest_dir);
                return Err(EditorError::Internal(format!("imported photo {photo_id} missing from catalog")));
            };
            Ok(ImportResult { photo, already_in_library: false })
        })
    }
}
