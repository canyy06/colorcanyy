//! Rendering previews and thumbnails, and releasing cached image memory.

use crate::export::size_only;
use crate::{DateStamp, Editor, EditorError, PresetAmount, catch, check_photo, limits, presets};
use lightcraft_engine::catalog::PhotoId;
use lightcraft_engine::export::output_size;
use lightcraft_engine::pipeline::{MaskView, Overlay, Rendered};
use lightcraft_engine::{RenderJob, Session};
use std::sync::PoisonError;
use std::sync::atomic::Ordering;

/// RGBA8 pixels, row by row without padding.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct PixelImage {
    pub width: u32,
    pub height: u32,
    pub rgba: Vec<u8>,
}

impl PixelImage {
    pub(crate) fn from_rendered(rendered: Rendered) -> Result<Self, EditorError> {
        let image = rendered.image;
        let width = u32::try_from(image.width).map_err(|_| EditorError::Internal("rendered image width overflows u32".into()))?;
        let height = u32::try_from(image.height).map_err(|_| EditorError::Internal("rendered image height overflows u32".into()))?;
        Ok(Self { width, height, rgba: image.data.into_flattened() })
    }
}

/// Request for one rendered preview image.
#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct PreviewRequest {
    pub photo_id: u64,
    pub max_width: u32,
    pub max_height: u32,
    pub draft: bool,
    /// The photo as it was added, with the crop and the turns it has now.
    #[uniffi(default = false)]
    pub before: bool,
    /// The mask to show in half-transparent red. One that selects nothing or is gone leaves the photo as it is.
    #[uniffi(default = None)]
    pub mask_overlay: Option<u32>,
    /// A preset to show the photo with, without changing it: on the settings from before the applied one, as
    /// [`Editor::apply_preset`] would put it there. Left out when `before` is set.
    #[uniffi(default = None)]
    pub preset: Option<PresetAmount>,
    /// A date stamp to show the photo with, where [`Editor::export_photo`] puts it. Left out when `before` is set.
    #[uniffi(default = None)]
    pub stamp: Option<DateStamp>,
}

/// What draws the mask `id` over a render.
pub(crate) fn overlay(id: Option<u32>) -> Overlay {
    let id = id.and_then(|id| u16::try_from(id).ok());
    id.map_or(Overlay::None, |id| Overlay::Mask { id, view: MaskView::Color, color: [255, 0, 0], opacity: 50 })
}

/// Drop the decoded sources and the previews held in memory.
pub(crate) fn trim(session: &mut Session) {
    session.media.clear_sources();
    // Evict only memory entries; `PreviewCache::clear` would also wipe the disk cache.
    while session.media.rendered.evict_oldest().is_some() {}
}

impl Editor {
    /// Build a render job under the session lock, run it without holding the lock, and accept its decoded source.
    pub(crate) fn run_render(&self, build: impl FnOnce(&mut Session) -> Result<Option<RenderJob>, EditorError>) -> Result<Rendered, EditorError> {
        let (job, trims) = {
            let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            (build(&mut session)?, self.trims.load(Ordering::Relaxed))
        };
        let Some(job) = job else {
            return Err(EditorError::Corrupt("could not prepare render".into()));
        };
        let result = job.run();
        if let Err(e) = &result.rendered {
            return Err(EditorError::Corrupt(e.clone()));
        }
        {
            let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            session.accept(&result);
            // Android asked for memory while this ran: it must not fill it again
            if self.trims.load(Ordering::Relaxed) != trims {
                trim(&mut session);
            }
        }
        result.rendered.map_err(EditorError::Corrupt)
    }
}

#[uniffi::export]
impl Editor {
    /// Render a preview fitting `request.max_width` × `request.max_height` with crop applied; never enlarged.
    pub fn render_preview(&self, request: PreviewRequest) -> Result<PixelImage, EditorError> {
        catch("Editor::render_preview", || {
            if request.max_width == 0 || request.max_height == 0 {
                return Err(EditorError::InvalidRequest("preview dimensions must be non-zero".into()));
            }
            request.stamp.as_ref().map_or(Ok(()), DateStamp::check)?;
            let max_w = request.max_width.min(limits::MAX_PREVIEW_EDGE) as usize;
            let max_h = request.max_height.min(limits::MAX_PREVIEW_EDGE) as usize;
            let rendered = self.run_render(|session| {
                let preset = request.preset.as_ref().filter(|_| !request.before);
                let photo = presets::shown(session, request.photo_id, preset)?;
                // The engine fills the box and picks its source by the box's longer side, so the box is first cut to
                // the cropped photo's own size and shape: a tall screen must not open a wide photo at full size.
                let (w, h) = output_size(&photo, &size_only(None));
                let (max_w, max_h) = (max_w.min(w), max_h.min(h));
                let at = |side: usize, by: usize, of: usize| ((side * by + of / 2) / of.max(1)).max(1);
                let (max_w, max_h) = if max_w * h > max_h * w { (at(max_h, w, h), max_h) } else { (max_w, at(max_w, h, w)) };
                let job = if request.before {
                    session.render_job(photo.id, max_w, max_h, true, true)
                } else if preset.is_some() {
                    presets::job(session, &photo, max_w, max_h)
                } else {
                    session.loupe_job(photo.id, max_w, max_h, true)
                };
                let job = job.map(|job| job.with_overlay(overlay(request.mask_overlay)));
                Ok(job.map(|job| if request.draft { job.draft() } else { job }))
            })?;
            let mut image = PixelImage::from_rendered(rendered)?;
            if let Some(stamp) = request.stamp.as_ref().filter(|_| !request.before) {
                let frame = (image.width as usize, image.height as usize);
                stamp.draw_on(&mut image, frame, (0, 0))?;
            }
            Ok(image)
        })
    }

    /// Render a thumbnail for `photo_id` at the engine's bucket for `long_edge`.
    pub fn thumbnail(&self, photo_id: u64, long_edge: u32) -> Result<PixelImage, EditorError> {
        catch("Editor::thumbnail", || {
            if long_edge == 0 {
                return Err(EditorError::InvalidRequest("thumbnail long_edge must be non-zero".into()));
            }
            let rendered = self.run_render(|session| {
                check_photo(session, photo_id)?;
                Ok(session.thumb_job(PhotoId(photo_id), long_edge as usize))
            })?;
            PixelImage::from_rendered(rendered)
        })
    }

    /// Drop decoded sources and in-memory previews while keeping the disk thumbnail cache intact.
    pub fn trim_memory(&self) {
        let _ = lightcraft_engine::guard::catch("Editor::trim_memory", || {
            let mut session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            self.trims.fetch_add(1, Ordering::Relaxed);
            trim(&mut session);
        });
    }
}
