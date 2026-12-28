//! The date stamp: a line of text in a corner of the photo, drawn over the preview and into the exported file.

use crate::{EditorError, PixelImage};
use ab_glyph::{Font, FontRef, GlyphId, PxScale, point};
use lightcraft_codecs::{EncodeImage, EncodeMeta, Samples, encode_png};
use lightcraft_engine::export::{Anchor, Watermark};
use std::path::Path;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{Duration, SystemTime};

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum StampFont {
    /// A seven-segment clock. Only digits, spaces and `.`, `:`, `-`.
    Segment,
    /// An old terminal screen.
    Terminal,
    /// An 8-bit game.
    Pixel,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum StampCorner {
    TopLeft,
    TopRight,
    BottomLeft,
    BottomRight,
}

/// A line of text in a corner of the photo as shown. Not an edit: the library does not keep it.
#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct DateStamp {
    /// One line of 1 to 40 characters that the font has.
    pub text: String,
    pub font: StampFont,
    /// 0xRRGGBB, sRGB.
    pub color: u32,
    /// The height of a digit as a part of the photo's short edge, 0.01 to 0.15. Text too long for the photo is drawn smaller.
    pub size: f64,
    pub corner: StampCorner,
}

const MAX_CHARS: usize = 40;
/// The distance to the photo's edges, as a part of its short edge.
const INSET: f32 = 0.04;
/// The engine draws no graphic narrower than this part of the photo.
const MIN_GRAPHIC: usize = 100;

/// The text laid out in the font's own units, with the edges of what is drawn (`top` upwards).
struct Line {
    font: FontRef<'static>,
    glyphs: Vec<(GlyphId, f32)>,
    left: f32,
    right: f32,
    top: f32,
    bottom: f32,
    digit: f32,
}

/// A stamp drawn for a photo of one size: how much of each pixel the text covers, and where its corner lies.
struct Drawn {
    x: usize,
    y: usize,
    width: usize,
    height: usize,
    cover: Vec<u8>,
}

fn invalid(why: &str) -> EditorError {
    EditorError::InvalidRequest(format!("the stamp's {why}"))
}

impl StampFont {
    fn load(self) -> Result<FontRef<'static>, EditorError> {
        let file: &'static [u8] = match self {
            Self::Segment => include_bytes!("../fonts/DSEG7Classic-Bold.ttf"),
            Self::Terminal => include_bytes!("../fonts/VT323-Regular.ttf"),
            Self::Pixel => include_bytes!("../fonts/PressStart2P-Regular.ttf"),
        };
        FontRef::try_from_slice(file).map_err(|e| EditorError::Internal(e.to_string()))
    }
}

impl DateStamp {
    fn line(&self) -> Result<Line, EditorError> {
        if !(0.01..=0.15).contains(&self.size) {
            return Err(invalid("size is 0.01 to 0.15"));
        }
        if self.color > 0xFF_FFFF {
            return Err(invalid("color is 0xRRGGBB"));
        }
        if self.text.chars().count() > MAX_CHARS {
            return Err(invalid("text has at most 40 characters"));
        }
        let font = self.font.load()?;
        let segment = self.font == StampFont::Segment;
        let eight = font.glyph_id('8');
        let digit = font.outline(eight).ok_or_else(|| EditorError::Internal("a stamp font without digits".into()))?.bounds;
        // DSEG gives a dot no width and sets "1" at the right of its cell: there what is drawn is set at even distances
        let cell = font.h_advance_unscaled(eight);
        let gap = cell - digit.width();
        let mut line = Line {
            glyphs: Vec::new(),
            left: f32::INFINITY,
            right: f32::NEG_INFINITY,
            top: f32::NEG_INFINITY,
            bottom: f32::INFINITY,
            digit: digit.height().abs(),
            font,
        };
        let mut pen = 0.0;
        for c in self.text.chars() {
            let id = line.font.glyph_id(c);
            if c.is_control() || id.0 == 0 || segment && !matches!(c, '0'..='9' | ' ' | '.' | ':' | '-') {
                return Err(invalid("font does not have every character of its text"));
            }
            let Some(outline) = line.font.outline(id) else {
                pen += if segment { cell * 0.55 } else { line.font.h_advance_unscaled(id) };
                continue;
            };
            // in font units, so that `min.y` is the upper edge
            let ink = outline.bounds;
            let x = if segment { pen - ink.min.x } else { pen };
            line.glyphs.push((id, x));
            line.left = line.left.min(x + ink.min.x);
            line.right = line.right.max(x + ink.max.x);
            line.top = line.top.max(ink.min.y);
            line.bottom = line.bottom.min(ink.max.y);
            pen += if segment { ink.width() + gap } else { line.font.h_advance_unscaled(id) };
        }
        if line.glyphs.is_empty() {
            return Err(invalid("text is empty"));
        }
        Ok(line)
    }

    /// Refuse what cannot be drawn, before any work is done for it.
    pub(crate) fn check(&self) -> Result<(), EditorError> {
        self.line().map(|_| ())
    }

    fn rgb(&self) -> [u8; 3] {
        let [_, r, g, b] = self.color.to_be_bytes();
        [r, g, b]
    }

    /// The stamp for a photo of `width` × `height` pixels.
    fn draw(&self, width: usize, height: usize) -> Result<Drawn, EditorError> {
        let line = self.line()?;
        let (w, h) = (width as f32, height as f32);
        let short = w.min(h);
        let inset = INSET * short;
        let scale = (self.size as f32 * short / line.digit)
            .min((w - 2.0 * inset) / (line.right - line.left))
            .min((h - 2.0 * inset) / (line.top - line.bottom));
        let at_right = matches!(self.corner, StampCorner::TopRight | StampCorner::BottomRight);
        let at_bottom = matches!(self.corner, StampCorner::BottomLeft | StampCorner::BottomRight);
        let text_width = (((line.right - line.left) * scale).ceil() as usize).max(1);
        let stamp_width = text_width.max(width.div_ceil(MIN_GRAPHIC));
        let stamp_height = (((line.top - line.bottom) * scale).ceil() as usize).max(1);
        let start = if at_right { stamp_width - text_width } else { 0 };
        let mut cover = vec![0.0_f32; stamp_width * stamp_height];
        let size = PxScale::from(scale * line.font.height_unscaled());
        for &(id, x) in &line.glyphs {
            let place = point(start as f32 + (x - line.left) * scale, line.top * scale);
            let Some(glyph) = line.font.outline_glyph(id.with_scale_and_position(size, place)) else { continue };
            let from = glyph.px_bounds().min;
            glyph.draw(|x, y, c| {
                let (x, y) = (from.x as i64 + i64::from(x), from.y as i64 + i64::from(y));
                let (Ok(x), Ok(y)) = (usize::try_from(x), usize::try_from(y)) else { return };
                if x < stamp_width
                    && let Some(pixel) = cover.get_mut(y * stamp_width + x)
                {
                    *pixel += c;
                }
            });
        }
        // to the pixel what the engine works out for a graphic, so that the file has the stamp where the preview showed it
        let x = if at_right { w - inset - stamp_width as f32 } else { inset };
        let y = if at_bottom { h - inset - stamp_height as f32 } else { inset };
        let cover = cover.into_iter().map(|c| (c.clamp(0.0, 1.0) * 255.0).round() as u8).collect();
        Ok(Drawn { x: x as usize, y: y as usize, width: stamp_width, height: stamp_height, cover })
    }

    /// Draw the stamp of a photo of `frame` pixels onto `image`, the part of it that starts at `at`.
    pub(crate) fn draw_on(&self, image: &mut PixelImage, frame: (usize, usize), at: (usize, usize)) -> Result<(), EditorError> {
        let stamp = self.draw(frame.0, frame.1)?;
        let color = self.rgb();
        let width = image.width as usize;
        for (y, row) in image.rgba.chunks_exact_mut((width * 4).max(1)).enumerate() {
            let Some(line) = (at.1 + y).checked_sub(stamp.y).filter(|y| *y < stamp.height) else { continue };
            for (x, pixel) in row.as_chunks_mut::<4>().0.iter_mut().enumerate() {
                let Some(column) = (at.0 + x).checked_sub(stamp.x).filter(|x| *x < stamp.width) else { continue };
                let cover = f32::from(stamp.cover.get(line * stamp.width + column).copied().unwrap_or(0)) / 255.0;
                for (p, c) in pixel.iter_mut().zip(color) {
                    *p = (f32::from(*p) + (f32::from(c) - f32::from(*p)) * cover).round() as u8;
                }
            }
        }
        Ok(())
    }

    /// The stamp of an exported photo of `width` × `height` pixels, written to `path` for the engine to draw: its own
    /// text stamps have one font.
    pub(crate) fn watermark(&self, width: usize, height: usize, path: &Path) -> Result<Watermark, EditorError> {
        let stamp = self.draw(width, height)?;
        let [r, g, b] = self.rgb();
        let rgba: Vec<u8> = stamp.cover.iter().flat_map(|a| [r, g, b, *a]).collect();
        let image = EncodeImage { width: stamp.width as u32, height: stamp.height as u32, channels: 4, samples: Samples::U8(&rgba) };
        let png = encode_png(&image, &EncodeMeta::default()).map_err(|e| EditorError::Internal(e.to_string()))?;
        std::fs::write(path, png)?;
        // The engine keeps the picture it decoded last for each path, and knows a new one by its time only. Two quick
        // exports can get the same one from the clock. A name for each export would keep every picture in memory.
        static WRITTEN: AtomicU64 = AtomicU64::new(1);
        let time = SystemTime::UNIX_EPOCH + Duration::from_secs(WRITTEN.fetch_add(1, Ordering::Relaxed));
        std::fs::File::options().write(true).open(path)?.set_modified(time)?;
        Ok(Watermark {
            image: path.to_str().ok_or_else(|| EditorError::InvalidRequest("non-UTF-8 output folder".into()))?.into(),
            image_width: stamp.width as f32 / width as f32,
            anchor: match self.corner {
                StampCorner::TopLeft => Anchor::TopLeft,
                StampCorner::TopRight => Anchor::TopRight,
                StampCorner::BottomLeft => Anchor::BottomLeft,
                StampCorner::BottomRight => Anchor::BottomRight,
            },
            inset_x: INSET,
            inset_y: INSET,
            opacity: 1.0,
            shadow: false,
            ..Watermark::default()
        })
    }
}
