//! Rendering the visible part of a photo that is zoomed in, with the detail the photo has there.

use crate::export::size_only;
use crate::{DateStamp, Editor, EditorError, PixelImage, PresetAmount, catch, limits, presets, preview};
use lightcraft_engine::catalog::{MediaKind, Photo};
use lightcraft_engine::export::output_size;
use lightcraft_engine::media::SourceRef;
use lightcraft_engine::pipeline::geometry::Frame;
use lightcraft_engine::pipeline::spots::window_for_reads_checked;
use lightcraft_engine::pipeline::{PixelWindow, Rendered};
use lightcraft_engine::{RenderJob, Session, SourceLevel};
use std::sync::{PoisonError, TryLockError};

/// The part of a photo to render. The edges go from 0 to 1 across the photo as shown, cropped and turned; what lies
/// outside it is left out.
#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct RegionRequest {
    pub photo_id: u64,
    pub left: f64,
    pub top: f64,
    pub right: f64,
    pub bottom: f64,
    pub max_width: u32,
    pub max_height: u32,
    /// The photo as it was added, with the crop and the turns it has now.
    #[uniffi(default = false)]
    pub before: bool,
    #[uniffi(default = false)]
    pub draft: bool,
    /// As in [`crate::PreviewRequest`].
    #[uniffi(default = None)]
    pub mask_overlay: Option<u32>,
    /// As in [`crate::PreviewRequest`].
    #[uniffi(default = None)]
    pub preset: Option<PresetAmount>,
    /// As in [`crate::PreviewRequest`]; only what lies in the region is drawn.
    #[uniffi(default = None)]
    pub stamp: Option<DateStamp>,
}

/// A rendered part of a photo, and the edges it really has: the ones asked for, moved to whole pixels.
#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct RegionImage {
    pub image: PixelImage,
    pub left: f64,
    pub top: f64,
    pub right: f64,
    pub bottom: f64,
    /// Less detail than asked for, because more did not fit in memory.
    pub reduced: bool,
}

/// What the wide adjustments (clarity, dehaze) read around a pixel, as a part of the frame's long edge and at most in
/// pixels: the desktop app's margin.
const MARGIN: f64 = 0.045;
const MAX_MARGIN: f64 = 3072.0;

/// Where a region lies in the whole photo drawn `frame` pixels large.
struct Cut {
    frame: (usize, usize),
    region: PixelWindow,
    /// The region with its margin: what the engine renders.
    window: PixelWindow,
    reduced: bool,
}

impl Cut {
    fn new(request: &RegionRequest, size: (usize, usize), scale: f64, reduced: bool) -> Self {
        let edge = |full: usize| ((full as f64 * scale).round() as usize).max(1);
        let frame = (edge(size.0), edge(size.1));
        let span = |from: f64, to: f64, full: usize, max: u32| {
            let at = |edge: f64| (edge * full as f64).round() as usize;
            let start = at(from).min(full - 1);
            (start, at(to).saturating_sub(start).clamp(1, (max as usize).min(full - start)))
        };
        let (x, w) = span(request.left, request.right, frame.0, request.max_width);
        let (y, h) = span(request.top, request.bottom, frame.1, request.max_height);
        let margin = (frame.0.max(frame.1) as f64 * MARGIN).min(MAX_MARGIN).ceil() as usize;
        let widen = |start: usize, len: usize, full: usize| {
            let from = start.saturating_sub(margin);
            (from, (start + len + margin).min(full) - from)
        };
        let ((wx, ww), (wy, wh)) = (widen(x, w, frame.0), widen(y, h, frame.1));
        Self { frame, region: PixelWindow { x, y, w, h }, window: PixelWindow { x: wx, y: wy, w: ww, h: wh }, reduced }
    }

    /// The region out of the rendered window.
    fn image(&self, rendered: &Rendered) -> Result<RegionImage, EditorError> {
        let image = &rendered.image;
        let (x, y) = (self.region.x - self.window.x, self.region.y - self.window.y);
        // the engine rounds the frame itself, which can leave it a pixel smaller
        let (w, h) = (self.region.w.min(image.width.saturating_sub(x)), self.region.h.min(image.height.saturating_sub(y)));
        let mut rgba = Vec::with_capacity(w * h * 4);
        for row in y..y + h {
            let start = row * image.width + x;
            rgba.extend_from_slice(image.data.get(start..start + w).unwrap_or_default().as_flattened());
        }
        if rgba.is_empty() || rgba.len() != w * h * 4 {
            return Err(EditorError::Internal("the rendered window does not hold the region".into()));
        }
        let part = |at: usize, full: usize| at as f64 / full as f64;
        Ok(RegionImage {
            image: PixelImage { width: w as u32, height: h as u32, rgba },
            left: part(self.region.x, self.frame.0),
            top: part(self.region.y, self.frame.1),
            right: part(self.region.x + w, self.frame.0),
            bottom: part(self.region.y + h, self.frame.1),
            reduced: self.reduced,
        })
    }
}

/// [`Session::region_job`] with other settings than the photo has: `photo` holds them.
fn job_with_settings(session: &mut Session, photo: &Photo, (full_w, full_h): (usize, usize), window: PixelWindow) -> Option<RenderJob> {
    let mut job = presets::job(session, photo, full_w, full_h)?;
    let (w, h) = (photo.width.max(1) as usize, photo.height.max(1) as usize);
    let frame = Frame::with_lens(w, h, &photo.develop, true, photo.embedded_lens.as_deref());
    let reads = window.clamped(full_w, full_h);
    window_for_reads_checked(&photo.develop, &frame, full_w, full_h, frame.px_per_long(full_w), reads)?;
    job.request.window = Some(window);
    Some(job)
}

impl Editor {
    /// Whether developing `job`'s window from the photo at full size stays within what this device can spare; makes
    /// room for it by letting go of what other photos left in memory.
    fn full_size_fits(&self, session: &mut Session, job: &RenderJob, window: PixelWindow) -> bool {
        let Some(photo) = session.catalog.photo(job.photo) else { return false };
        let source = u64::from(photo.width) * u64::from(photo.height);
        let pixels = window.w as u64 * window.h as u64;
        let is_raw = photo.kind == MediaKind::Raw;
        let needed = limits::export_bytes(source, pixels, &job.settings, is_raw);
        if !limits::export_fits(self.device_ram_bytes, needed) {
            return false;
        }
        let more =
            if matches!(job.source, SourceRef::Loaded(_)) { pixels.saturating_mul(limits::bytes_per_output_pixel(&job.settings)) } else { needed };
        if !limits::export_fits(self.device_ram_bytes, more.saturating_add(session.media.held() as u64)) {
            preview::trim(session);
        }
        true
    }

    /// The render of the region with the most detail that is asked for, is there and fits in memory.
    fn region_job(&self, session: &mut Session, photo: &Photo, request: &RegionRequest, may_open_full: bool) -> Option<(RenderJob, Cut)> {
        let size = output_size(photo, &size_only(None));
        let long = f64::from(photo.width.max(photo.height).max(1));
        let fill = |max: u32, part: f64, full: usize| f64::from(max) / (part * full as f64);
        let mut scale = fill(request.max_width, request.right - request.left, size.0)
            .min(fill(request.max_height, request.bottom - request.top, size.1))
            .min(1.0);
        let mut reduced = false;
        for _ in 0..16 {
            let cut = Cut::new(request, size, scale, reduced);
            let (w, h) = cut.frame;
            // the engine refuses a window whose spots read more of the photo than one render can hold
            let job = if request.before {
                session.region_job_before(photo.id, w, h, cut.window, true)
            } else if request.preset.is_some() {
                job_with_settings(session, photo, cut.frame, cut.window)
            } else {
                session.region_job(photo.id, w, h, cut.window, true)
            };
            if let Some(job) = job
                && (job.level != SourceLevel::Full || may_open_full && self.full_size_fits(session, &job, cut.window))
            {
                return Some((job, cut));
            }
            // next the most the smaller copy that previews are made from has to give
            scale = if reduced { scale * 0.8 } else { scale.min((SourceLevel::Preview.max_edge() - 1) as f64 / long) };
            reduced = true;
        }
        None
    }
}

#[uniffi::export]
impl Editor {
    /// Render the asked part of the photo, as large as fits `max_width` × `max_height`; never enlarged. Where the detail
    /// needs more memory than there is, the image comes out smaller and says so. One region renders at a time; other
    /// calls do not wait for it.
    pub fn render_region(&self, request: RegionRequest) -> Result<RegionImage, EditorError> {
        catch("Editor::render_region", || {
            let mut request = request;
            for edge in [&mut request.left, &mut request.top, &mut request.right, &mut request.bottom] {
                *edge = edge.clamp(0.0, 1.0);
            }
            // (also refuses an edge that is not a number)
            let has_area = request.left < request.right && request.top < request.bottom;
            if !has_area || request.max_width == 0 || request.max_height == 0 {
                return Err(EditorError::InvalidRequest("the region and its image must not be empty".into()));
            }
            request.stamp.as_ref().map_or(Ok(()), DateStamp::check)?;
            request.max_width = request.max_width.min(limits::MAX_PREVIEW_EDGE);
            request.max_height = request.max_height.min(limits::MAX_PREVIEW_EDGE);
            // two photos opened at full size at once would not fit in memory, nor would one beside an export
            let _one = self.regions.lock().unwrap_or_else(PoisonError::into_inner);
            let no_export = match self.exports.try_lock() {
                Ok(guard) => Some(guard),
                Err(TryLockError::Poisoned(e)) => Some(e.into_inner()),
                Err(TryLockError::WouldBlock) => None,
            };
            let mut cut = None;
            let rendered = self.run_render(|session| {
                let photo = presets::shown(session, request.photo_id, request.preset.as_ref().filter(|_| !request.before))?;
                let Some((job, at)) = self.region_job(session, &photo, &request, no_export.is_some()) else { return Ok(None) };
                cut = Some(at);
                let job = job.with_overlay(preview::overlay(request.mask_overlay));
                Ok(Some(if request.draft { job.draft() } else { job }))
            })?;
            let cut = cut.ok_or_else(|| EditorError::Internal("no region was rendered".into()))?;
            let mut part = cut.image(&rendered)?;
            if let Some(stamp) = request.stamp.as_ref().filter(|_| !request.before) {
                stamp.draw_on(&mut part.image, cut.frame, (cut.region.x, cut.region.y))?;
            }
            Ok(part)
        })
    }
}
