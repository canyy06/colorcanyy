//! What an import must refuse, and what it must leave behind when it does: nothing.

use crate::history_tests::{develop, run};
use crate::import_tests::dng_edited;
use crate::tests::Scratch;
use crate::{Editor, EditorError, ImportResult, limits};
use lightcraft_codecs::{ChromaSubsampling, EncodeImage, EncodeMeta, JxlOptions, Samples, encode_jpeg, encode_jxl, encode_png};
use lightcraft_engine::catalog::{PhotoId, Source};
use lightcraft_raw::{BlackLevel, Cfa, ColorData, DngWriteOptions, OpcodeLists, Orientation, RawData, RawFormat, RawImage, Rect, write_dng};
use serde_json::json;
use std::path::{Path, PathBuf};

/// The device RAM `Scratch::open` states.
const RAM: u64 = 256 << 20;

fn pixels(width: u32, height: u32, seed: u8) -> Vec<u8> {
    (0..width * height * 4).map(|i| (i % 251) as u8 ^ seed).collect()
}

fn png(width: u32, height: u32, seed: u8) -> Vec<u8> {
    let data = pixels(width, height, seed);
    encode_png(&EncodeImage { width, height, channels: 4, samples: Samples::U8(&data) }, &EncodeMeta::default()).unwrap()
}

/// A PNG with a whole header, so that only decoding its pixels finds the damage.
fn damaged_png(seed: u8) -> Vec<u8> {
    let mut bytes = png(64, 48, seed);
    let data = bytes.windows(4).position(|w| w == b"IDAT").unwrap() + 4;
    bytes[data..data + 40].fill(0xff);
    bytes
}

fn jpeg() -> Vec<u8> {
    let data = pixels(64, 48, 0);
    let img = EncodeImage { width: 64, height: 48, channels: 4, samples: Samples::U8(&data) };
    encode_jpeg(&img, 90, ChromaSubsampling::S420, &EncodeMeta::default()).unwrap()
}

/// A file in the folder Kotlin copies a picked photo to.
pub(crate) fn source(dir: &Scratch, name: &str, bytes: &[u8]) -> PathBuf {
    let folder = dir.path().join("cache");
    std::fs::create_dir_all(&folder).unwrap();
    let path = folder.join(name);
    std::fs::write(&path, bytes).unwrap();
    path
}

fn import(editor: &Editor, path: &Path) -> Result<ImportResult, EditorError> {
    editor.import_photo(path.to_str().unwrap().into())
}

/// Every file under `library/Originals`.
fn originals(dir: &Scratch) -> Vec<PathBuf> {
    let mut found = Vec::new();
    let mut folders = vec![dir.path().join("library").join("Originals")];
    while let Some(folder) = folders.pop() {
        for entry in std::fs::read_dir(folder).into_iter().flatten() {
            let path = entry.unwrap().path();
            if path.is_dir() { folders.push(path) } else { found.push(path) }
        }
    }
    found
}

#[track_caller]
fn assert_nothing_kept(dir: &Scratch, editor: &Editor) {
    assert!(editor.photos().unwrap().is_empty(), "{:?}", editor.session.lock().unwrap().catalog.photos().count());
    assert_eq!(editor.session.lock().unwrap().catalog.photos().count(), 0);
    assert_eq!(originals(dir), Vec::<PathBuf>::new());
}

#[test]
fn what_is_not_a_supported_photo_is_refused_as_unsupported() {
    let dir = Scratch::new();
    let editor = dir.open();
    let mut heic = vec![0, 0, 0, 24];
    heic.extend_from_slice(b"ftypheic\0\0\0\0mif1heic");
    heic.resize(256, 0);
    for (name, bytes) in [("note.txt", b"not a photo".to_vec()), ("photo.heic", b"not a photo".to_vec()), ("phone.heic", heic)] {
        let result = import(&editor, &source(&dir, name, &bytes));
        assert!(matches!(result, Err(EditorError::Unsupported(_))), "{name}: {result:?}");
    }
    assert_nothing_kept(&dir, &editor);
}

#[test]
fn what_is_named_as_a_photo_but_is_not_one_is_corrupt() {
    let dir = Scratch::new();
    let editor = dir.open();
    for (name, bytes) in [("note.jpg", b"not a photo".to_vec()), ("empty.PNG", Vec::new())] {
        let result = import(&editor, &source(&dir, name, &bytes));
        assert!(matches!(result, Err(EditorError::Corrupt(_))), "{name}: {result:?}");
    }
    assert_nothing_kept(&dir, &editor);
}

#[test]
fn a_cut_or_damaged_file_is_corrupt_and_leaves_nothing() {
    let dir = Scratch::new();
    let editor = dir.open();
    let cut = jpeg();
    let cut = &cut[..cut.len() / 2];
    let damaged = damaged_png(0);
    for (name, bytes) in [("cut.jpg", cut), ("damaged.png", damaged.as_slice())] {
        let result = import(&editor, &source(&dir, name, bytes));
        assert!(matches!(result, Err(EditorError::Corrupt(_))), "{name}: {result:?}");
    }
    assert_nothing_kept(&dir, &editor);
}

#[test]
fn a_refused_photo_does_not_come_back_when_the_app_is_killed() {
    let dir = Scratch::new();
    let editor = dir.open();
    let good = import(&editor, &source(&dir, "good.png", &png(8, 8, 1))).unwrap().photo.id;
    let result = import(&editor, &source(&dir, "damaged.png", &damaged_png(2)));
    assert!(matches!(result, Err(EditorError::Corrupt(_))), "{result:?}");
    // the log has a thread of its own, which is done long before a person closes the app
    editor.session.lock().unwrap().flush_log().unwrap();
    let after = dir.open_as_after_a_kill();
    assert_eq!(after.photos().unwrap().iter().map(|p| p.id).collect::<Vec<_>>(), [good]);
    let log = std::fs::read_to_string(dir.path().join("library").join("catalog.log")).unwrap();
    assert!(log.contains("good.png") && !log.contains("damaged.png"), "a photo that does not decode is never recorded, not even for a moment");
}

#[test]
fn a_photo_with_too_many_pixels_is_refused_from_its_header() {
    let dir = Scratch::new();
    let editor = dir.open();
    let mut bytes = jpeg();
    let frame = bytes.windows(2).position(|w| w[0] == 0xff && (0xc0..=0xc2).contains(&w[1])).unwrap();
    // marker, length, precision, then height and width
    bytes[frame + 5..frame + 9].copy_from_slice(&[0x0f, 0xa0, 0x0f, 0xa0]);
    assert!(4000 * 4000 > limits::max_pixels(RAM, 12));
    let result = import(&editor, &source(&dir, "huge.jpg", &bytes));
    assert!(matches!(result, Err(EditorError::TooLarge(_))), "{result:?}");
    assert_nothing_kept(&dir, &editor);
}

#[test]
fn a_format_that_is_opened_whole_may_have_fewer_pixels() {
    let dir = Scratch::new();
    let editor = dir.open();
    // 487 MB were measured for 24 MP of this kind: the largest that fits a fifth of the RAM is 1599 x 1599
    let result = import(&editor, &source(&dir, "large.png", &png(1700, 1700, 0)));
    assert!(matches!(result, Err(EditorError::TooLarge(_))), "{result:?}");
    assert_nothing_kept(&dir, &editor);
    import(&editor, &source(&dir, "fits.png", &png(1500, 1500, 0))).unwrap();
}

#[test]
fn a_jpeg_xl_photo_is_measured_before_it_is_decoded() {
    let dir = Scratch::new();
    let editor = dir.open();
    let data = vec![90; 1000 * 1000 * 3];
    let image = EncodeImage { width: 1000, height: 1000, channels: 3, samples: Samples::U8(&data) };
    let mut bytes = encode_jxl(&image, &JxlOptions::default(), &EncodeMeta::default()).unwrap();
    // the size is all that is left, so decoding it would say that the file is damaged
    bytes.truncate(bytes.len() / 2);
    let result = import(&editor, &source(&dir, "large.jxl", &bytes));
    assert!(matches!(result, Err(EditorError::TooLarge(_))), "{result:?}");
    assert_nothing_kept(&dir, &editor);
}

#[test]
fn a_raw_photo_is_measured_by_its_sensor_not_by_its_crop() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (width, height) = (2400, 2000);
    let raw = RawImage {
        format: RawFormat::Dng,
        width,
        height,
        cpp: 1,
        data: RawData::U16(vec![900; width * height]),
        cfa: Cfa::bayer("RGGB"),
        bits: 12,
        black: BlackLevel::uniform(64.0),
        white: vec![4095.0],
        active_area: Rect::new(0, 0, width, height),
        crop: Rect::new(1000, 900, 64, 48),
        orientation: Orientation::Normal,
        color: ColorData::default(),
        wb_multipliers: None,
        linearized: false,
        pixel_aspect: 1.0,
        opcodes: OpcodeLists::default(),
        metadata: Default::default(),
        lens_metadata: Default::default(),
    };
    let bytes = write_dng(&raw, &DngWriteOptions::default()).unwrap();
    let result = import(&editor, &source(&dir, "sensor.dng", &bytes));
    assert!(matches!(result, Err(EditorError::TooLarge(_))), "{result:?}");
    assert_nothing_kept(&dir, &editor);
}

#[test]
fn a_file_over_the_size_limit_is_refused() {
    let dir = Scratch::new();
    let editor = dir.open();
    let path = source(&dir, "big.jpg", &jpeg());
    std::fs::File::options().write(true).open(&path).unwrap().set_len(limits::max_file_bytes(RAM) + 1).unwrap();
    let result = import(&editor, &path);
    assert!(matches!(result, Err(EditorError::TooLarge(_))), "{result:?}");
    assert_nothing_kept(&dir, &editor);
}

#[test]
fn a_path_that_is_not_a_file_is_refused() {
    let dir = Scratch::new();
    let editor = dir.open();
    let file = source(&dir, "a.png", &png(8, 8, 0));
    let folder = file.parent().unwrap();
    let file = file.to_str().unwrap();
    for path in [
        String::new(),
        "a.png".into(),
        folder.to_str().unwrap().into(),
        folder.join("..").to_str().unwrap().into(),
        folder.join("missing.png").to_str().unwrap().into(),
        format!("{file}/"),
    ] {
        let result = editor.import_photo(path.clone());
        assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "{path:?}: {result:?}");
    }
    assert_nothing_kept(&dir, &editor);
}

#[test]
fn the_library_gets_its_own_copy_and_the_source_is_left_alone() {
    let dir = Scratch::new();
    let editor = dir.open();
    let bytes = png(8, 8, 0);
    let path = source(&dir, "holiday.png", &bytes);
    let imported = import(&editor, &path).unwrap();
    assert!(!imported.already_in_library);
    assert_eq!(imported.photo.file_name, "holiday.png");
    assert_eq!(std::fs::read(&path).unwrap(), bytes);
    let copies = originals(&dir);
    assert_eq!(copies.len(), 1, "{copies:?}");
    assert_eq!(std::fs::read(&copies[0]).unwrap(), bytes);

    // Kotlin deletes its copy, and the app restarts
    std::fs::remove_file(&path).unwrap();
    drop(editor);
    let editor = dir.open();
    assert_eq!(editor.photo(imported.photo.id).unwrap().file_name, "holiday.png");
    let session = editor.session.lock().unwrap();
    let Source::File { path: stored } = &session.catalog.photo(PhotoId(imported.photo.id)).unwrap().source else { panic!("not a file") };
    assert_eq!(std::fs::read(stored).unwrap(), bytes);
}

#[test]
fn the_same_content_is_not_added_twice_and_the_same_name_does_not_collide() {
    let dir = Scratch::new();
    let editor = dir.open();
    let first = import(&editor, &source(&dir, "a.png", &png(8, 8, 1))).unwrap();
    let again = import(&editor, &source(&dir, "b.png", &png(8, 8, 1))).unwrap();
    assert!(again.already_in_library);
    assert_eq!(again.photo.id, first.photo.id);
    assert_eq!(originals(&dir).len(), 1);

    let other = import(&editor, &source(&dir, "a.png", &png(8, 8, 2))).unwrap();
    assert!(!other.already_in_library);
    assert_eq!(other.photo.file_name, "a.png");
    assert_eq!(originals(&dir).len(), 2);
    assert_eq!(editor.photos().unwrap().iter().map(|p| p.id).collect::<Vec<_>>(), [other.photo.id, first.photo.id]);
}

#[test]
fn an_import_does_not_end_a_drag_or_change_the_active_photo() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &source(&dir, "a.png", &png(8, 8, 1))).unwrap().photo.id;
    editor.execute(Some(a), "develop.beginInteraction".into(), json!({"label": "Exposure"}).to_string()).unwrap();
    let before = editor.session.lock().unwrap().active();
    import(&editor, &source(&dir, "b.png", &png(8, 8, 2))).unwrap();
    assert!(matches!(import(&editor, &source(&dir, "c.png", &damaged_png(3))), Err(EditorError::Corrupt(_))));
    let session = editor.session.lock().unwrap();
    assert_eq!(session.active(), before);
    assert!(session.interaction.is_some());
}

/// A raw photo with a small JPEG inside, as cameras write them; `damaged`: from which byte its raw data is noise.
fn dng_with_jpeg(damaged: Option<usize>) -> Vec<u8> {
    let mut b = crate::import_tests::dng_packed(128, 96, [0.5, 1.0, 0.7]);
    let u32_at = |b: &[u8], at: usize| u32::from_le_bytes(b[at..at + 4].try_into().unwrap()) as usize;
    let ifd = u32_at(&b, 4);
    let entries = usize::from(u16::from_le_bytes([b[ifd], b[ifd + 1]]));
    let value =
        |b: &[u8], tag: u16| (0..entries).map(|i| ifd + 2 + 12 * i).find(|&at| b[at..at + 2] == tag.to_le_bytes()).map(|at| u32_at(b, at + 8));
    let (tile, len) = (value(&b, 324).unwrap(), value(&b, 325).unwrap());
    if let Some(from) = damaged {
        b[tile + from..tile + len].fill(0xab);
    }
    let picture = jpeg();
    let at = b.len();
    b.extend_from_slice(&picture);
    b.resize(b.len().next_multiple_of(2), 0);
    let second = b.len();
    let next = ifd + 2 + 12 * entries;
    b[next..next + 4].copy_from_slice(&(second as u32).to_le_bytes());
    let tags: [(u16, u32); 8] = [(254, 1), (256, 64), (257, 48), (259, 7), (262, 6), (273, at as u32), (278, 48), (279, picture.len() as u32)];
    b.extend_from_slice(&(tags.len() as u16).to_le_bytes());
    for (tag, value) in tags {
        b.extend_from_slice(&[tag.to_le_bytes(), 4u16.to_le_bytes()].concat());
        b.extend_from_slice(&[1u32.to_le_bytes(), value.to_le_bytes()].concat());
    }
    b.extend_from_slice(&[0; 4]);
    b
}

#[test]
fn a_raw_with_damaged_pixels_is_not_replaced_by_the_jpeg_inside_it() {
    let dir = Scratch::new();
    let editor = dir.open();
    // the header of the raw data, which is looked at first, and what follows it
    for from in [0, 2, 60] {
        let bytes = dng_with_jpeg(Some(from));
        let shown = lightcraft_engine::files::load_bytes(&bytes, 256);
        assert!(shown.is_ok_and(|(_, info)| !info.raw), "{from}: the engine does not use the JPEG, so this shows nothing");
        let result = import(&editor, &source(&dir, "a.dng", &bytes));
        assert!(matches!(result, Err(EditorError::Corrupt(_))), "{from}: {result:?}");
        assert!(editor.photos().unwrap().is_empty() && originals(&dir).is_empty());
    }

    let whole = import(&editor, &source(&dir, "b.dng", &dng_with_jpeg(None))).unwrap();
    assert!(whole.photo.is_raw);
}

#[test]
fn importing_a_photo_again_brings_its_lost_or_shortened_copy_back() {
    let dir = Scratch::new();
    let editor = dir.open();
    let bytes = png(64, 48, 1);
    let path = source(&dir, "a.png", &bytes);
    let id = import(&editor, &path).unwrap().photo.id;
    let copy = originals(&dir).pop().unwrap();
    editor.execute(Some(id), "develop.set".into(), json!({"control": "light.exposure", "value": 1.0}).to_string()).unwrap();
    let show = || {
        editor.render_preview(crate::PreviewRequest {
            photo_id: id,
            max_width: 40,
            max_height: 40,
            draft: false,
            before: false,
            mask_overlay: None,
            preset: None,
            stamp: None,
        })
    };

    for lose in [|p: &Path| std::fs::remove_file(p).unwrap(), |p: &Path| std::fs::write(p, b"short").unwrap()] {
        lose(&copy);
        editor.trim_memory();
        let _ = show();
        let again = import(&editor, &path).unwrap();
        assert!(again.already_in_library && again.photo.id == id && again.photo.edited);
        assert_eq!(std::fs::read(&copy).unwrap(), bytes);
        editor.trim_memory();
        show().unwrap();
    }
}

#[test]
fn an_import_does_not_read_the_photo_while_the_other_calls_wait() {
    let dir = Scratch::new();
    let editor = dir.open();
    editor.session.lock().unwrap().media.file_probe = Some(std::sync::Arc::new(|_| Err("read under the session's lock".into())));
    let result = import(&editor, &source(&dir, "a.png", &png(64, 48, 1)));
    assert!(result.is_ok(), "{result:?}");
}

/// `count` heal spots, as another program writes them.
fn spots(count: usize) -> String {
    let spot = |i: usize| {
        let (x, y) = (0.1 + (i % 29) as f64 * 0.027, 0.1 + (i % 23) as f64 * 0.034);
        format!(
            r#"<rdf:li><rdf:Description crs:SpotType="heal"><crs:Masks><rdf:Seq><rdf:li crs:What="Mask/Ellipse" crs:X="{x}" crs:Y="{y}" crs:SizeX="0.01"/></rdf:Seq></crs:Masks></rdf:Description></rdf:li>"#
        )
    };
    format!("<crs:RetouchAreas><rdf:Seq>{}</rdf:Seq></crs:RetouchAreas>", (0..count).map(spot).collect::<String>())
}

/// `count` masks, each with one painted line of `points` points.
fn painted_masks(count: usize, points: usize) -> String {
    let line: String =
        (0..points).map(|i| format!("<rdf:li>d {} {}</rdf:li>", 0.1 + (i % 29) as f64 * 0.027, 0.1 + (i % 23) as f64 * 0.034)).collect();
    let mask = format!(
        r#"<rdf:li><rdf:Description crs:CorrectionActive="true" crs:LocalExposure2012="0.25"><crs:CorrectionMasks><rdf:Seq><rdf:li><rdf:Description crs:What="Mask/Paint" crs:MaskValue="1" crs:Radius="0.02"><crs:Dabs><rdf:Seq>{line}</rdf:Seq></crs:Dabs></rdf:Description></rdf:li></rdf:Seq></crs:CorrectionMasks></rdf:Description></rdf:li>"#
    );
    format!("<crs:MaskGroupBasedCorrections><rdf:Seq>{}</rdf:Seq></crs:MaskGroupBasedCorrections>", mask.repeat(count))
}

fn import_with_edits(editor: &Editor, dir: &Scratch, name: &str, parts: &str) -> ImportResult {
    let bytes = dng_edited(640, 480, 0.0, r#"crs:Exposure2012="+0.50""#, parts, |x, y| (64 + (x * 7 + y * 13) % 3000) as u16);
    import(editor, &source(dir, name, &bytes)).unwrap()
}

/// Each spot and each part of a mask is drawn on its own: the first thumbnail of such a photo could take hours.
#[test]
fn a_raw_with_more_spots_and_masks_than_a_phone_can_draw_comes_without_them() {
    let dir = Scratch::new();
    let editor = dir.open();
    // a spot's own point counts too, so 197 spots are the most
    let mixed = spots(150) + &painted_masks(100, 1);
    for (name, parts) in [
        ("spots", spots(1000)),
        ("masks", painted_masks(1000, 1)),
        ("a long line", painted_masks(1, 20_001)),
        ("mixed", mixed),
        ("one spot more", spots(198)),
    ] {
        let imported = import_with_edits(&editor, &dir, &format!("{name}.dng"), &parts);
        assert!(imported.spots_and_masks_left_out, "{name}");
        let photo = imported.photo.id;
        let left = develop(&editor, photo);
        assert_eq!((left.spots.len(), left.masks.len()), (0, 0), "{name}");
        assert_eq!(left.light.exposure, 0.5, "{name}: the other settings stay");

        // nor does the app being closed at once: what the import left on the disk is all the next start has
        editor.session.lock().unwrap().flush_log().unwrap();
        assert_eq!(develop(&dir.open_as_after_a_kill(), photo), left, "{name}");

        // no step of the history brings them back
        run(&editor, photo, "develop.set", json!({"control": "light.contrast", "value": 10.0}));
        run(&editor, photo, "history.restore", json!({"index": 0}));
        assert_eq!(develop(&editor, photo), left, "{name}");
    }
}

#[test]
fn a_raw_with_as_many_spots_and_masks_as_people_make_keeps_them_all() {
    let dir = Scratch::new();
    let editor = dir.open();
    // the last two are the most there can be, and a portrait that was painted on for long comes in between
    for (name, spot_count, masks, points) in [("a", 120, 10, 200), ("a portrait", 150, 12, 1200), ("spots", 197, 0, 0), ("painted", 100, 10, 2000)] {
        let imported = import_with_edits(&editor, &dir, &format!("{name}.dng"), &(spots(spot_count) + &painted_masks(masks, points)));
        assert!(!imported.spots_and_masks_left_out, "{name}");
        let all = develop(&editor, imported.photo.id);
        assert_eq!((all.spots.len(), all.masks.len()), (spot_count, masks), "{name}");
    }
}

/// A photo with settings of our own, as this program writes them into a file.
fn dng_with_settings(settings: &serde_json::Value) -> Vec<u8> {
    let settings = settings.to_string().replace('"', "&quot;");
    let edits = format!(r#"xmlns:lc="http://ns.lightcraft.app/lc/1.0/" lc:settings="{settings}""#);
    dng_edited(64, 48, 0.1, &edits, "", |x, y| (64 + (x * 7 + y * 13) % 3000) as u16)
}

/// The app finds a spot by its first point.
#[test]
fn a_spot_without_points_in_the_photos_own_file_is_left_out() {
    let dir = Scratch::new();
    let editor = dir.open();
    let settings = json!({"light": {"exposure": 0.5}, "spots": [{"points": []}, {"points": [{"x": 0.5, "y": 0.6}]}, {}]});
    let imported = import(&editor, &source(&dir, "a.dng", &dng_with_settings(&settings))).unwrap();
    assert!(!imported.spots_and_masks_left_out, "nothing that could be seen is missing");
    let photo = imported.photo.id;
    let left = develop(&editor, photo);
    assert_eq!(left.light.exposure, 0.5);
    assert_eq!(left.spots.iter().map(|s| s.points.len()).collect::<Vec<_>>(), [1]);

    // no step of the history brings them back
    run(&editor, photo, "develop.set", json!({"control": "light.contrast", "value": 10.0}));
    run(&editor, photo, "history.restore", json!({"index": 0}));
    assert_eq!(develop(&editor, photo), left);
}

/// A number too large for its field is written as nothing, which cannot be read back: the library would not open again.
#[test]
fn no_photo_keeps_the_library_from_opening_again() {
    let dir = Scratch::new();
    let editor = dir.open();
    let point = |x: f64, y: f64| json!({"x": x, "y": y});
    let painted = |at: serde_json::Value, pressure: f64| json!({"kind": "brush", "strokes": [{"points": [at], "size": 0.1, "pressure": [pressure]}]});
    let mask = |shape: serde_json::Value| json!({"masks": [{"components": [{"shape": shape}], "adjust": {"exposure": 1.0}}], "geometry": {"vertical": 60.0}});
    let line = |start, end| mask(json!({"kind": "linear", "start": start, "end": end}));
    let library = dir.path().join("library");
    let (mut taken, mut refused, mut refused_late) = (0, 0, 0);
    for (i, settings) in [
        mask(painted(point(0.5, 0.5), 1.0)),
        mask(painted(point(0.5, 0.5), 1e39)),
        json!({"lens_blur": {"enabled": true, "blur_strokes": [{"points": [point(0.5, 0.5)], "pressure": [1e39]}]}}),
        // the perspective moves a mask when the photo is opened first, which can make a number too large only then
        line(point(1.7e308, 0.2), point(-1.7e308, 0.7)),
        line(point(0.2, 1.7e308), point(0.4, 0.7)),
        mask(painted(point(1.7e308, 1.7e308), 1.0)),
        line(point(0.2, 0.2), point(0.4, 0.7)),
    ]
    .iter()
    .enumerate()
    {
        let name = format!("{i}.dng");
        let before = editor.photos().unwrap().len();
        let result = import(&editor, &source(&dir, &name, &dng_with_settings(settings)));
        editor.session.lock().unwrap().flush_log().unwrap();
        let recorded = std::fs::read_to_string(library.join("catalog.log")).unwrap().contains(&name);
        match &result {
            Ok(imported) => {
                taken += 1;
                assert_eq!(develop(&editor, imported.photo.id).masks.len(), 1, "{settings}");
            }
            Err(EditorError::Corrupt(_)) if recorded => refused_late += 1,
            Err(EditorError::Corrupt(_)) => refused += 1,
            Err(e) => panic!("{settings}: {e:?}"),
        }
        assert_eq!(editor.photos().unwrap().len(), before + usize::from(result.is_ok()), "{settings}");
        assert_eq!(dir.open_as_after_a_kill().photos().unwrap(), editor.photos().unwrap(), "{settings}");
        if i == 0 || i == 6 {
            assert!(result.is_ok(), "an ordinary mask is no reason to refuse: {result:?}");
        }
    }
    assert!(taken >= 2 && refused == 2 && refused_late > 0, "{taken} {refused} {refused_late}");
    let photos = editor.photos().unwrap();
    drop(editor);
    // closing writes the whole library anew
    assert_eq!(dir.open().photos().unwrap(), photos);
}
