//! The date stamp: what may be written, where it lands, and that the exported file has it where the preview showed it.

use crate::tests::Scratch;
use crate::{
    DateStamp, Editor, EditorError, ExportFormat, ExportListener, ExportMetadata, ExportSettings, ExportStage, PhotoInfo, PixelImage, PreviewRequest,
    RegionRequest, StampCorner, StampFont,
};
use ab_glyph::{Font, FontRef};
use lightcraft_codecs::{ChromaSubsampling, DecodeOptions, EncodeImage, EncodeMeta, Samples, decode, encode_jpeg};
use lightcraft_engine::catalog::PhotoId;
use lightcraft_meta::{DateTime, Metadata, write_exif};
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::{Duration, SystemTime};

const GREY: u8 = 90;
const CORNERS: [StampCorner; 4] = [StampCorner::TopLeft, StampCorner::TopRight, StampCorner::BottomLeft, StampCorner::BottomRight];
const FONTS: [StampFont; 3] = [StampFont::Segment, StampFont::Terminal, StampFont::Pixel];

struct Answer(bool);

impl ExportListener for Answer {
    fn on_stage(&self, _: ExportStage) -> bool {
        self.0
    }
}

fn stamp(text: &str, font: StampFont, corner: StampCorner) -> DateStamp {
    DateStamp { text: text.into(), font, color: 0xFF_8000, size: 0.05, corner }
}

/// A plain grey photo taken at `date`, as a JPEG.
fn import(editor: &Editor, dir: &Scratch, (width, height): (u32, u32), date: Option<&str>) -> PhotoInfo {
    let data = vec![GREY; (width * height * 3) as usize];
    let exif = write_exif(&Metadata { capture_time: date.and_then(DateTime::parse_iso), ..Metadata::default() });
    let image = EncodeImage { width, height, channels: 3, samples: Samples::U8(&data) };
    let jpeg = encode_jpeg(&image, 95, ChromaSubsampling::S444, &EncodeMeta { exif: Some(&exif), ..EncodeMeta::default() }).unwrap();
    let path = dir.path().join(format!("{width}{}.jpg", date.unwrap_or("none").replace([':', '.', '+'], "")));
    std::fs::write(&path, jpeg).unwrap();
    editor.import_photo(path.to_str().unwrap().into()).unwrap().photo
}

fn preview(editor: &Editor, photo_id: u64, max: u32, before: bool, stamp: Option<DateStamp>) -> Result<PixelImage, EditorError> {
    let (max_width, max_height) = (max, max);
    editor.render_preview(PreviewRequest { photo_id, max_width, max_height, draft: false, before, mask_overlay: None, preset: None, stamp })
}

fn settings(stamp: Option<DateStamp>) -> ExportSettings {
    ExportSettings { format: ExportFormat::Png, quality: 90, long_edge: None, metadata: ExportMetadata::None, remove_location: true, stamp }
}

fn out_dir(dir: &Scratch) -> PathBuf {
    let out = dir.path().join("out");
    std::fs::create_dir_all(&out).unwrap();
    out
}

/// The pixels of an exported file, in the preview's form.
fn exported(editor: &Editor, dir: &Scratch, photo: u64, settings: ExportSettings) -> PixelImage {
    let out = out_dir(dir);
    let file = editor.export_photo(photo, settings, out.to_str().unwrap().into(), Box::new(Answer(true))).unwrap();
    let left: Vec<_> = std::fs::read_dir(&out).unwrap().map(|e| e.unwrap().path()).collect();
    assert_eq!(left, [PathBuf::from(&file.path)], "only the photo is left in the folder");
    let image = decode(&std::fs::read(&file.path).unwrap(), DecodeOptions::default()).unwrap().to_srgb8();
    std::fs::remove_file(&file.path).unwrap();
    PixelImage { width: file.width, height: file.height, rgba: image.data.into_flattened() }
}

/// The edges of what is not plain grey: left, top, right, bottom.
fn marked(image: &PixelImage) -> Option<(u32, u32, u32, u32)> {
    let mut edges = None;
    for (i, p) in image.rgba.chunks(4).enumerate() {
        if p[..3].iter().any(|v| v.abs_diff(GREY) > 12) {
            let (x, y) = (i as u32 % image.width, i as u32 / image.width);
            let (l, t, r, b) = edges.unwrap_or((x, y, x, y));
            edges = Some((l.min(x), t.min(y), r.max(x), b.max(y)));
        }
    }
    edges
}

#[test]
fn the_exported_file_has_the_stamp_where_the_preview_showed_it() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, (901, 603), None).id;
    for font in FONTS {
        for corner in CORNERS {
            let stamp = stamp("26.12.2026 14:30", font, corner);
            let shown = preview(&editor, photo, 2000, false, Some(stamp.clone())).unwrap();
            let file = exported(&editor, &dir, photo, settings(Some(stamp)));
            assert_eq!((shown.width, shown.height), (file.width, file.height));
            let apart = shown.rgba.iter().zip(&file.rgba).map(|(a, b)| a.abs_diff(*b)).max().unwrap();
            assert!(apart <= 2, "{font:?} {corner:?}: {apart} levels apart");

            let (left, top, right, bottom) = marked(&file).unwrap();
            let margin = (603.0 * 0.04) as u32;
            let (dx, dy) = (left.min(file.width - 1 - right), top.min(file.height - 1 - bottom));
            assert!(dx.abs_diff(margin) <= 2 && dy.abs_diff(margin) <= 2, "{font:?} {corner:?}: {dx} and {dy} from the edges, not {margin}");
            assert_eq!(left > file.width / 3, matches!(corner, StampCorner::TopRight | StampCorner::BottomRight), "{font:?} {corner:?}");
            assert_eq!(top > file.height / 2, matches!(corner, StampCorner::BottomLeft | StampCorner::BottomRight), "{font:?} {corner:?}");
            assert!((bottom - top + 1).abs_diff((603.0 * 0.05) as u32) <= 2, "{font:?}: {} high", bottom - top + 1);
        }
    }
}

/// The engine tells a new stamp from the last one by the time of its file, and on a phone the clock can stand still
/// between two quick exports.
#[test]
fn each_stamp_file_has_a_time_of_its_own() {
    struct Time(PathBuf, Arc<Mutex<Vec<SystemTime>>>);
    impl ExportListener for Time {
        fn on_stage(&self, stage: ExportStage) -> bool {
            if stage == ExportStage::Rendering {
                self.1.lock().unwrap().push(std::fs::metadata(&self.0).unwrap().modified().unwrap());
            }
            true
        }
    }
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, (64, 48), None).id;
    let out = out_dir(&dir);
    let times = Arc::new(Mutex::new(Vec::new()));
    for text in ["1", "2"] {
        let settings = settings(Some(stamp(text, StampFont::Segment, StampCorner::TopLeft)));
        let listener = Time(out.join(".stamp.png"), times.clone());
        editor.export_photo(photo, settings, out.to_str().unwrap().into(), Box::new(listener)).unwrap();
    }
    let times = times.lock().unwrap();
    assert!(times[1].duration_since(times[0]).unwrap() >= Duration::from_secs(1), "{times:?}");
}

#[test]
fn a_smaller_file_and_a_smaller_preview_have_the_stamp_at_the_same_place() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, (1200, 800), None).id;
    let wanted = stamp("26.12.2026", StampFont::Terminal, StampCorner::BottomRight);
    let full = marked(&preview(&editor, photo, 2000, false, Some(wanted.clone())).unwrap()).unwrap();
    let half = exported(&editor, &dir, photo, ExportSettings { long_edge: Some(600), ..settings(Some(wanted.clone())) });
    let small = marked(&half).unwrap();
    for (a, b) in [(full.0, small.0), (full.1, small.1), (full.2, small.2), (full.3, small.3)] {
        assert!(a.abs_diff(2 * b) <= 4, "{full:?} at full size, {small:?} at half");
    }
    // turned, it stays at the lower right of what is seen
    editor.execute(Some(photo), "photo.rotateRight".into(), "{}".into()).unwrap();
    let turned = preview(&editor, photo, 2000, false, Some(wanted)).unwrap();
    assert_eq!((turned.width, turned.height), (800, 1200));
    let (_, top, right, bottom) = marked(&turned).unwrap();
    assert!(top > 1100 && right.abs_diff(767) <= 2 && bottom.abs_diff(1167) <= 2, "{top} {right} {bottom}");
}

#[test]
fn a_region_shows_the_part_of_the_stamp_that_lies_in_it() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, (1000, 600), None).id;
    let stamp = stamp("26.12.2026", StampFont::Segment, StampCorner::BottomRight);
    let whole = preview(&editor, photo, 2000, false, Some(stamp.clone())).unwrap();
    let region = |[left, top, right, bottom]: [f64; 4], before| {
        let (max_width, max_height, stamp) = (2000, 2000, Some(stamp.clone()));
        let request = RegionRequest {
            photo_id: photo,
            left,
            top,
            right,
            bottom,
            max_width,
            max_height,
            before,
            draft: false,
            mask_overlay: None,
            preset: None,
            stamp,
        };
        editor.render_region(request).unwrap().image
    };
    let part = region([0.85, 0.8, 1.0, 1.0], false);
    assert_eq!((part.width, part.height), (150, 120));
    for y in 0..120_usize {
        for x in 0..150_usize {
            let (a, b) = (&part.rgba[(y * 150 + x) * 4..][..3], &whole.rgba[((y + 480) * 1000 + x + 850) * 4..][..3]);
            assert!(a.iter().zip(b).all(|(a, b)| a.abs_diff(*b) <= 2), "{a:?} and {b:?} at {x}, {y}");
        }
    }
    assert!(marked(&part).is_some_and(|(left, ..)| left == 0), "the stamp goes on to the left of the region");
    assert_eq!(marked(&region([0.0, 0.0, 0.5, 0.5], false)), None);
    assert_eq!(marked(&region([0.5, 0.5, 1.0, 1.0], true)), None, "the photo as it was has no stamp");
}

#[test]
fn a_stamp_is_no_edit_and_is_not_on_the_photo_before() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, (300, 200), None);
    let wanted = Some(stamp("2026", StampFont::Pixel, StampCorner::TopLeft));
    assert!(marked(&preview(&editor, photo.id, 300, false, wanted.clone()).unwrap()).is_some());
    assert_eq!(marked(&preview(&editor, photo.id, 300, true, wanted.clone()).unwrap()), None);
    exported(&editor, &dir, photo.id, settings(wanted));
    assert_eq!(editor.photo(photo.id).unwrap(), photo);
    assert_eq!(marked(&editor.thumbnail(photo.id, 256).unwrap()), None);
    assert_eq!(marked(&exported(&editor, &dir, photo.id, settings(None))), None, "the last stamp is not kept");
}

#[test]
fn a_cancelled_export_leaves_no_stamp_behind() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, (300, 200), None).id;
    let out = out_dir(&dir);
    let settings = settings(Some(stamp("2026", StampFont::Pixel, StampCorner::TopLeft)));
    let result = editor.export_photo(photo, settings, out.to_str().unwrap().into(), Box::new(Answer(false)));
    assert!(matches!(result, Err(EditorError::Cancelled(_))), "{result:?}");
    assert_eq!(std::fs::read_dir(&out).unwrap().count(), 0);
}

#[test]
fn text_too_long_for_the_photo_is_drawn_smaller() {
    let dir = Scratch::new();
    let editor = dir.open();
    for size in [(200, 900), (2400, 60)] {
        let photo = import(&editor, &dir, size, None).id;
        for (text, font) in [("8888888888888888888888888888888888888888", StampFont::Pixel), ("1", StampFont::Segment)] {
            for corner in CORNERS {
                let stamp = DateStamp { size: 0.15, ..stamp(text, font, corner) };
                let shown = preview(&editor, photo, 2400, false, Some(stamp.clone())).unwrap();
                let file = exported(&editor, &dir, photo, settings(Some(stamp)));
                let (a, b) = (marked(&shown).unwrap(), marked(&file).unwrap());
                assert_eq!(a, b, "{size:?} {font:?} {corner:?}");
                assert!(b.0 > 0 && b.1 > 0 && b.2 < file.width - 1 && b.3 < file.height - 1, "{size:?} {font:?}: {b:?} is cut off");
            }
        }
    }
}

#[test]
fn a_stamp_that_cannot_be_drawn_is_refused_everywhere() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, (300, 200), None).id;
    let good = stamp("26.12.2026", StampFont::Terminal, StampCorner::TopLeft);
    let long = "8".repeat(41);
    let mut bad: Vec<DateStamp> =
        ["", "   ", "26\n12", "26\t12", "日", long.as_str()].map(|text| DateStamp { text: text.into(), ..good.clone() }).into();
    bad.extend(["26/12", "26,12", "'26", "A", "Ş"].map(|text| stamp(text, StampFont::Segment, StampCorner::TopLeft)));
    bad.extend([0.0, 0.009, 0.151, f64::NAN, f64::INFINITY].map(|size| DateStamp { size, ..good.clone() }));
    bad.push(DateStamp { color: 0x0100_0000, ..good.clone() });
    for stamp in bad {
        let shown = preview(&editor, photo, 300, true, Some(stamp.clone()));
        assert!(matches!(shown, Err(EditorError::InvalidRequest(_))), "{stamp:?}");
        let out = out_dir(&dir);
        let file = editor.export_photo(photo, settings(Some(stamp.clone())), out.to_str().unwrap().into(), Box::new(Answer(true)));
        assert!(matches!(file, Err(EditorError::InvalidRequest(_))), "{stamp:?}");
    }
    let longest = "8".repeat(40);
    for (text, font) in
        [(longest.as_str(), StampFont::Segment), ("26-12 '26/12, ĞğİıŞşÇçÖöÜü", StampFont::Terminal), ("Ağustos '26", StampFont::Pixel)]
    {
        assert!(preview(&editor, photo, 300, false, Some(stamp(text, font, StampCorner::TopLeft))).is_ok(), "{text}");
    }
}

/// What the app's text field lets through has to match the files.
#[test]
fn the_fonts_have_the_characters_the_app_offers() {
    let fonts: [(&[u8], &str); 3] = [
        (include_bytes!("../fonts/DSEG7Classic-Bold.ttf"), "0123456789 .:-"),
        (include_bytes!("../fonts/VT323-Regular.ttf"), "0123456789 .:-/',ABCÇDEFGĞHIİJKLMNOÖPRSŞTUÜVYZabcçdefgğhıijklmnoöprsştuüvyz"),
        (include_bytes!("../fonts/PressStart2P-Regular.ttf"), "0123456789 .:-/',ABCÇDEFGĞHIİJKLMNOÖPRSŞTUÜVYZabcçdefgğhıijklmnoöprsştuüvyz"),
    ];
    for (file, text) in fonts {
        let font = FontRef::try_from_slice(file).unwrap();
        let missing: String = text.chars().filter(|c| font.glyph_id(*c).0 == 0).collect();
        assert_eq!(missing, "");
    }
}

/// With the font's own widths a dot would lie on the digit before it and "1" far from the one before.
#[test]
fn the_segments_are_set_at_even_distances() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, (2000, 1000), None).id;
    let stamp = DateStamp { size: 0.15, ..stamp("8.1-8", StampFont::Segment, StampCorner::TopLeft) };
    let shown = preview(&editor, photo, 2000, false, Some(stamp)).unwrap();
    let inked = |x: usize| (0..shown.height as usize).any(|y| shown.rgba[(y * 2000 + x) * 4].abs_diff(GREY) > 12);
    let columns: Vec<bool> = (0..2000).map(inked).collect();
    let runs: Vec<(bool, usize)> = columns.chunk_by(|a, b| a == b).map(|run| (run[0], run.len())).collect();
    // the photo's edge, five characters with four gaps between them, the rest of the photo
    assert_eq!(runs.len(), 11, "{runs:?}");
    let gap = 150.0 * (816.0 - 618.0) / 1000.0;
    for (ink, wide) in &runs[2..9] {
        assert!(*ink || (*wide as f64 - gap).abs() <= 2.0, "{runs:?}, not {gap} apart");
    }
}

#[test]
fn a_photo_says_when_it_was_taken_only_if_its_file_does() {
    let dir = Scratch::new();
    let editor = dir.open();
    let dates = [
        (Some("2026-07-04T12:30:05"), Some("2026-07-04T12:30:05")),
        (Some("2026-07-04T23:59:59.250+03:00"), Some("2026-07-04T23:59:59")),
        (None, None),
    ];
    for (i, (date, expected)) in dates.into_iter().enumerate() {
        let photo = import(&editor, &dir, (40 + i as u32, 30), date);
        assert_eq!(photo.captured_at.as_deref(), expected);
    }
    drop(editor);
    let mut kept: Vec<_> = dir.open().photos().unwrap().into_iter().map(|p| p.captured_at).collect();
    kept.reverse();
    assert_eq!(kept, dates.map(|(_, expected)| expected.map(String::from)));
}

#[test]
fn a_date_without_a_day_or_that_never_was_is_left_out() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import(&editor, &dir, (40, 30), None).id;
    let mut photo = (**editor.session.lock().unwrap().catalog.photo(PhotoId(id)).unwrap()).clone();
    for (kept, expected) in [("2026", None), ("2026-07", None), ("2026-02-30T10:00:00", None), ("2026-07-04", Some("2026-07-04T00:00:00"))] {
        photo.captured = Some(kept.into());
        assert_eq!(PhotoInfo::from_photo(&photo).captured_at.as_deref(), expected, "{kept}");
    }
}
