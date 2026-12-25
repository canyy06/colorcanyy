//! Ordinary import and photo-listing tests (refusals, copies, duplicates and drags are in `import_security_tests`).

use crate::tests::Scratch;
use crate::{Editor, EditorError, ImportResult};
use lightcraft_codecs::exif::minimal_exif;
use lightcraft_codecs::{ChromaSubsampling, EncodeImage, EncodeMeta, Samples, encode_jpeg, encode_png, encode_webp_lossless};
use lightcraft_raw::{
    BlackLevel, Cfa, ColorData, DngCompression, DngWriteOptions, Mat3, Opcode, OpcodeLists, Orientation, RawData, RawFormat, RawImage, Rect,
    write_dng,
};
use serde_json::json;
use std::path::PathBuf;

fn pixels(width: u32, height: u32, seed: u8) -> Vec<u8> {
    (0..width * height * 4).map(|i| (i % 251) as u8 ^ seed).collect()
}

fn write_source(dir: &Scratch, name: &str, bytes: &[u8]) -> PathBuf {
    let folder = dir.path().join("cache");
    std::fs::create_dir_all(&folder).unwrap();
    let path = folder.join(name);
    std::fs::write(&path, bytes).unwrap();
    path
}

fn import(editor: &Editor, path: &std::path::Path) -> Result<ImportResult, EditorError> {
    editor.import_photo(path.to_str().unwrap().into())
}

#[test]
fn jpeg_png_and_webp_import_with_their_dimensions() {
    let dir = Scratch::new();
    let editor = dir.open();

    let (jw, jh) = (24, 16);
    let jdata = pixels(jw, jh, 1);
    let jpeg = encode_jpeg(
        &EncodeImage { width: jw, height: jh, channels: 4, samples: Samples::U8(&jdata) },
        90,
        ChromaSubsampling::S420,
        &EncodeMeta::default(),
    )
    .unwrap();

    let (pw, ph) = (20, 12);
    let pdata = pixels(pw, ph, 2);
    let png = encode_png(&EncodeImage { width: pw, height: ph, channels: 4, samples: Samples::U8(&pdata) }, &EncodeMeta::default()).unwrap();

    let (ww, wh) = (18, 10);
    let wdata = pixels(ww, wh, 3);
    let webp =
        encode_webp_lossless(&EncodeImage { width: ww, height: wh, channels: 4, samples: Samples::U8(&wdata) }, &EncodeMeta::default()).unwrap();

    for (name, bytes, w, h) in [("a.jpg", jpeg, jw, jh), ("b.png", png, pw, ph), ("c.webp", webp, ww, wh)] {
        let imported = import(&editor, &write_source(&dir, name, &bytes)).unwrap();
        assert!(!imported.already_in_library);
        assert_eq!((imported.photo.width, imported.photo.height), (w, h), "{name}");
        assert!(!imported.photo.is_raw, "{name}");
        assert!(!imported.photo.favorite, "{name}");
        assert!(!imported.photo.edited, "{name}");
        assert_eq!(editor.photo(imported.photo.id).unwrap(), imported.photo);
    }
}

#[test]
fn jpeg_with_exif_orientation_6_reports_swapped_dimensions() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (stored_w, stored_h) = (32, 16);
    let data = pixels(stored_w, stored_h, 7);
    let exif = minimal_exif(6);
    let jpeg = encode_jpeg(
        &EncodeImage { width: stored_w, height: stored_h, channels: 4, samples: Samples::U8(&data) },
        90,
        ChromaSubsampling::S420,
        &EncodeMeta { exif: Some(&exif), ..Default::default() },
    )
    .unwrap();

    let imported = import(&editor, &write_source(&dir, "rotated.jpg", &jpeg)).unwrap();
    assert_eq!((imported.photo.width, imported.photo.height), (stored_h, stored_w));
}

#[test]
fn favorite_follows_flag_without_changing_revision() {
    let dir = Scratch::new();
    let editor = dir.open();
    let data = pixels(16, 12, 9);
    let png = encode_png(&EncodeImage { width: 16, height: 12, channels: 4, samples: Samples::U8(&data) }, &EncodeMeta::default()).unwrap();
    let initial = import(&editor, &write_source(&dir, "flag.png", &png)).unwrap().photo;
    assert!(!initial.favorite);

    editor.execute(Some(initial.id), "photo.flag".into(), json!({"flag": "pick"}).to_string()).unwrap();
    let picked = editor.photo(initial.id).unwrap();
    assert!(picked.favorite);
    assert_eq!(picked.revision, initial.revision);

    editor.execute(Some(initial.id), "photo.flag".into(), json!({"flag": "none"}).to_string()).unwrap();
    let cleared = editor.photo(initial.id).unwrap();
    assert!(!cleared.favorite);
    assert_eq!(cleared.revision, initial.revision);
}

#[test]
fn develop_set_changes_revision_and_edited() {
    let dir = Scratch::new();
    let editor = dir.open();
    let data = pixels(16, 12, 11);
    let png = encode_png(&EncodeImage { width: 16, height: 12, channels: 4, samples: Samples::U8(&data) }, &EncodeMeta::default()).unwrap();
    let before = import(&editor, &write_source(&dir, "edit.png", &png)).unwrap().photo;
    assert!(!before.edited);

    editor.execute(Some(before.id), "develop.set".into(), json!({"control": "light.exposure", "value": 1.0}).to_string()).unwrap();
    let after = editor.photo(before.id).unwrap();
    assert!(after.edited);
    assert_ne!(after.revision, before.revision);
}

#[test]
fn unknown_photo_id_is_invalid_request() {
    let dir = Scratch::new();
    let editor = dir.open();
    assert!(matches!(editor.photo(1), Err(EditorError::InvalidRequest(_))));
    assert!(matches!(editor.photo(u64::MAX), Err(EditorError::InvalidRequest(_))));
}

/// A raw photo whose camera read `neutral` as neutral.
pub(crate) fn dng(w: usize, h: usize, neutral: [f64; 3]) -> Vec<u8> {
    written(&raw_image(w, h, neutral), DngCompression::Uncompressed, None)
}

/// [`dng`] with its pixels in one compressed tile.
pub(crate) fn dng_packed(w: usize, h: usize, neutral: [f64; 3]) -> Vec<u8> {
    written(&raw_image(w, h, neutral), DngCompression::Lj92 { tile: 256 }, None)
}

/// [`dng`] whose lens bends straight lines: a point `r` from the middle (1 in the corners) was recorded at
/// `r * (1 + bend * r * r)`.
pub(crate) fn dng_with_lens(w: usize, h: usize, neutral: [f64; 3], bend: f64) -> Vec<u8> {
    written(&bent(raw_image(w, h, neutral), bend), DngCompression::Uncompressed, None)
}

/// The settings another program writes into a photo or a preset file: `edits` are its `crs:` attributes, `parts` its `crs:`
/// elements.
pub(crate) fn xmp(edits: &str, parts: &str) -> String {
    format!(
        r#"<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description rdf:about="" xmlns:crs="http://ns.adobe.com/camera-raw-settings/1.0/" {edits}>{parts}</rdf:Description></rdf:RDF></x:xmpmeta>"#
    )
}

/// [`dng_with_lens`] that another program has edited (see [`xmp`]). `light` is how bright each pixel is.
pub(crate) fn dng_edited(w: usize, h: usize, bend: f64, edits: &str, parts: &str, light: impl Fn(usize, usize) -> u16) -> Vec<u8> {
    let mut raw = bent(raw_image(w, h, [0.5, 1.0, 0.7]), bend);
    raw.data = RawData::U16((0..w * h).map(|i| light(i % w, i / w)).collect());
    written(&raw, DngCompression::Uncompressed, Some(xmp(edits, parts)))
}

fn bent(mut raw: RawImage, bend: f64) -> RawImage {
    raw.opcodes.list3.push(Opcode::WarpRectilinear { planes: vec![[1.0, bend, 0.0, 0.0, 0.0, 0.0]], center: [0.5, 0.5] });
    raw
}

fn written(raw: &RawImage, compression: DngCompression, xmp: Option<String>) -> Vec<u8> {
    write_dng(raw, &DngWriteOptions { compression, xmp, ..Default::default() }).unwrap()
}

fn raw_image(w: usize, h: usize, neutral: [f64; 3]) -> RawImage {
    let data: Vec<u16> = (0..w * h).map(|i| (64 + (i * 31) % 3000) as u16).collect();
    RawImage {
        format: RawFormat::Dng,
        width: w,
        height: h,
        cpp: 1,
        data: RawData::U16(data),
        cfa: Some(Cfa::bayer("RGGB").unwrap()),
        bits: 12,
        black: BlackLevel::uniform(64.0),
        white: vec![4095.0],
        active_area: Rect::new(0, 0, w, h),
        crop: Rect::new(0, 0, w, h),
        orientation: Orientation::from_exif(1),
        color: ColorData {
            illuminant: [21, 0],
            color_matrix: [Some(Mat3([[0.7, -0.1, -0.05], [-0.4, 1.2, 0.2], [-0.1, 0.2, 0.6]])), None],
            as_shot_neutral: Some(neutral),
            ..Default::default()
        },
        wb_multipliers: None,
        linearized: false,
        pixel_aspect: 1.0,
        opcodes: OpcodeLists::default(),
        metadata: Default::default(),
        lens_metadata: Default::default(),
    }
}

#[test]
fn dng_imports_as_raw() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (w, h) = (32, 24);
    let dng = dng(w, h, [0.5, 1.0, 0.7]);

    let imported = import(&editor, &write_source(&dir, "shot.dng", &dng)).unwrap();
    assert!(imported.photo.is_raw);
    assert_eq!((imported.photo.width, imported.photo.height), (w as u32, h as u32));
}
