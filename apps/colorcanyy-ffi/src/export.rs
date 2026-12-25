//! Writing a photo out as a JPEG, PNG or WebP file.

use crate::preview::trim;
use crate::{DateStamp, Editor, EditorError, catch, check_photo, limits};
use lightcraft_engine::Session;
use lightcraft_engine::catalog::{MediaKind, PhotoId};
use lightcraft_engine::export::{ExportOptions, MetadataPolicy, Resize, output_size, prepare_export};
use lightcraft_engine::pipeline::{OutputDepth, OutputSpace};
use std::path::PathBuf;
use std::sync::PoisonError;

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum ExportFormat {
    Jpeg,
    Png,
    Webp,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum ExportMetadata {
    All,
    AllExceptCamera,
    None,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum ExportStage {
    Rendering,
    Saving,
}

#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct ExportSettings {
    pub format: ExportFormat,
    /// 1–100.
    pub quality: u32,
    /// `None` is full size. A photo is never enlarged.
    pub long_edge: Option<u32>,
    pub metadata: ExportMetadata,
    #[uniffi(default = true)]
    pub remove_location: bool,
    /// Drawn into the photo: it stays readable whatever `metadata` leaves out.
    #[uniffi(default = None)]
    pub stamp: Option<DateStamp>,
}

#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct ExportedFile {
    pub path: String,
    pub file_name: String,
    pub mime_type: String,
    pub width: u32,
    pub height: u32,
}

#[uniffi::export(callback_interface)]
pub trait ExportListener: Send + Sync {
    /// `false` cancels the export.
    fn on_stage(&self, stage: ExportStage) -> bool;
}

fn options(settings: &ExportSettings) -> ExportOptions {
    use lightcraft_engine::export::ExportFormat as Format;
    ExportOptions {
        format: match settings.format {
            ExportFormat::Jpeg => Format::Jpeg,
            ExportFormat::Png => Format::Png,
            ExportFormat::Webp => Format::Webp,
        },
        quality: u8::try_from(settings.quality).unwrap_or(100),
        resize: settings.long_edge.map(|edge| Resize { value: edge as f32, ..Resize::default() }),
        metadata: match settings.metadata {
            ExportMetadata::All => MetadataPolicy::All,
            ExportMetadata::AllExceptCamera => MetadataPolicy::AllExceptCamera,
            ExportMetadata::None => MetadataPolicy::None,
        },
        remove_location: settings.remove_location,
        naming: "{name}_colorcanyy".into(),
        ..ExportOptions::default()
    }
}

pub(crate) fn size_only(long_edge: Option<u32>) -> ExportOptions {
    options(&ExportSettings {
        format: ExportFormat::Jpeg,
        quality: 90,
        long_edge,
        metadata: ExportMetadata::None,
        remove_location: true,
        stamp: None,
    })
}

impl Editor {
    /// Whether rendering the photo as `o` asks stays within what an export may use on this device.
    fn export_fits(&self, session: &mut Session, id: PhotoId, o: &ExportOptions) -> Result<bool, EditorError> {
        let photo = session.catalog.photo(id).ok_or_else(|| EditorError::InvalidRequest(format!("no such photo {}", id.0)))?;
        let full = u128::from(photo.width) * u128::from(photo.height);
        let long = u128::from(photo.width.max(photo.height).max(1));
        let is_raw = photo.kind == MediaKind::Raw;
        let (w, h) = output_size(photo, o);
        // the engine picks the source: a tight crop needs a larger one than its output suggests
        let job = session.export_job(id, w, h, OutputSpace::Srgb, OutputDepth::U8).map_err(EditorError::Corrupt)?;
        let edge = (job.level.max_edge() as u128).min(long);
        let source = u64::try_from(full * edge * edge / (long * long)).unwrap_or(u64::MAX);
        let bytes = limits::export_bytes(source, (w as u64).saturating_mul(h as u64), &job.settings, is_raw);
        Ok(limits::export_fits(self.device_ram_bytes, bytes))
    }
}

#[uniffi::export]
impl Editor {
    /// The largest long edge this photo can be exported at, or `None` when full size fits.
    pub fn max_export_long_edge(&self, photo_id: u64) -> Result<Option<u32>, EditorError> {
        catch("Editor::max_export_long_edge", || {
            let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            check_photo(&session, photo_id)?;
            let id = PhotoId(photo_id);
            if self.export_fits(&mut session, id, &size_only(None))? {
                return Ok(None);
            }
            let full = session.catalog.photo(id).map(|p| output_size(p, &size_only(None))).unwrap_or_default();
            let (mut fits, mut high) = (0, u32::try_from(full.0.max(full.1)).unwrap_or(u32::MAX).saturating_sub(1));
            while fits < high {
                let middle = fits + (high - fits).div_ceil(2);
                if self.export_fits(&mut session, id, &size_only(Some(middle)))? {
                    fits = middle;
                } else {
                    high = middle - 1;
                }
            }
            Ok(Some(fits))
        })
    }

    /// Write the photo into `output_dir`. One export runs at a time.
    pub fn export_photo(
        &self,
        photo_id: u64,
        settings: ExportSettings,
        output_dir: String,
        listener: Box<dyn ExportListener>,
    ) -> Result<ExportedFile, EditorError> {
        catch("Editor::export_photo", || {
            if !(1..=100).contains(&settings.quality) || settings.long_edge == Some(0) {
                return Err(EditorError::InvalidRequest("quality is 1 to 100 and the long edge is not zero".into()));
            }
            settings.stamp.as_ref().map_or(Ok(()), DateStamp::check)?;
            let folder = PathBuf::from(&output_dir);
            if !folder.is_absolute() || !folder.is_dir() {
                return Err(EditorError::InvalidRequest("the output folder must be an existing absolute path".into()));
            }
            let _one = self.exports.lock().unwrap_or_else(PoisonError::into_inner);
            check_photo(&self.session.lock().unwrap_or_else(PoisonError::into_inner), photo_id)?;
            // the listener is called with the engine unlocked: it may call back into the editor
            let go_on = |stage| {
                if listener.on_stage(stage) { Ok(()) } else { Err(EditorError::Cancelled("export cancelled".into())) }
            };

            let mut o = options(&settings);
            let stamp_file = folder.join(".stamp.png");
            let mut render = || {
                // refused before the listener hears of a stage
                let prepared = {
                    let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
                    check_photo(&session, photo_id)?;
                    let (w, h) = session.catalog.photo(PhotoId(photo_id)).map(|p| output_size(p, &o)).unwrap_or_default();
                    if settings.format == ExportFormat::Webp && w.max(h) > limits::MAX_WEBP_EDGE {
                        return Err(EditorError::TooLarge(format!("a WebP file has at most {} pixels a side", limits::MAX_WEBP_EDGE)));
                    }
                    if !self.export_fits(&mut session, PhotoId(photo_id), &o)? {
                        return Err(EditorError::OutOfMemory("not enough memory for this size; choose a smaller one".into()));
                    }
                    o.watermark = settings.stamp.as_ref().map(|stamp| stamp.watermark(w, h, &stamp_file)).transpose()?;
                    // what the photos looked at before left in memory would come on top
                    trim(&mut session);
                    prepare_export(&mut session, PhotoId(photo_id), &o, 1).map_err(EditorError::Corrupt)?
                };
                go_on(ExportStage::Rendering)?;
                prepared.run().map_err(EditorError::Corrupt)
            };
            let exported = render();
            if settings.stamp.is_some() {
                let _ = std::fs::remove_file(&stamp_file);
            }
            let exported = exported?;
            go_on(ExportStage::Saving)?;

            let path = folder.join(&exported.file_name);
            // a fixed name, so that no original's name can make it too long for the file system
            let part = folder.join(".export.part");
            std::fs::write(&part, &exported.bytes).and_then(|()| std::fs::rename(&part, &path)).inspect_err(|_| {
                let _ = std::fs::remove_file(&part);
            })?;
            let mime = match settings.format {
                ExportFormat::Jpeg => "image/jpeg",
                ExportFormat::Png => "image/png",
                ExportFormat::Webp => "image/webp",
            };
            Ok(ExportedFile {
                path: path.to_string_lossy().into_owned(),
                file_name: exported.file_name,
                mime_type: mime.into(),
                width: u32::try_from(exported.width).unwrap_or(u32::MAX),
                height: u32::try_from(exported.height).unwrap_or(u32::MAX),
            })
        })
    }
}
