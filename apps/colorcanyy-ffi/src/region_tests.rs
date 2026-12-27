//! Rendering a part of a zoomed photo: which part it is, how much detail it has, and what happens when memory is short.

use crate::delete_security_tests::stored;
use crate::tests::Scratch;
use crate::{Editor, EditorError, PixelImage, PreviewRequest, RegionImage, RegionRequest};
use lightcraft_codecs::{EncodeImage, EncodeMeta, Samples, encode_png};
use serde_json::{Value, json};
use std::sync::Arc;

const WIDE: (u32, u32) = (3600, 1200);

/// A library on a phone with `gigabytes` of memory.
fn open(dir: &Scratch, gigabytes: f64) -> Arc<Editor> {
    Editor::open(dir.path().to_str().unwrap().into(), (gigabytes * f64::from(1 << 30)) as u64).unwrap()
}

/// Four corners of different brightness, with fine detail everywhere.
fn import(editor: &Editor, dir: &Scratch, (width, height): (u32, u32)) -> u64 {
    let pixel = |i: u32| {
        let (x, y) = (i % width, i / width);
        let corner = 40 + 60 * u32::from(x >= width / 2) + 110 * u32::from(y >= height / 2);
        [corner as u8 + 30 * ((x / 2 + y / 2) % 2) as u8; 3]
    };
    let data: Vec<u8> = (0..width * height).flat_map(pixel).collect();
    let png = encode_png(&EncodeImage { width, height, channels: 3, samples: Samples::U8(&data) }, &EncodeMeta::default()).unwrap();
    let path = dir.path().join("photo.png");
    std::fs::write(&path, png).unwrap();
    editor.import_photo(path.to_str().unwrap().into()).unwrap().photo.id
}

fn run(editor: &Editor, photo: u64, command: &str, params: Value) {
    editor.execute(Some(photo), command.into(), params.to_string()).unwrap();
}

fn request(photo_id: u64, [left, top, right, bottom]: [f64; 4], max_width: u32, max_height: u32) -> RegionRequest {
    RegionRequest {
        photo_id,
        left,
        top,
        right,
        bottom,
        max_width,
        max_height,
        before: false,
        draft: false,
        mask_overlay: None,
        preset: None,
        stamp: None,
    }
}

fn preview(editor: &Editor, photo_id: u64, max: u32, before: bool) -> PixelImage {
    editor
        .render_preview(PreviewRequest {
            photo_id,
            max_width: max,
            max_height: max,
            draft: false,
            before,
            mask_overlay: None,
            preset: None,
            stamp: None,
        })
        .unwrap()
}

fn mean(image: &PixelImage) -> f64 {
    image.rgba.chunks(4).map(|p| f64::from(p[0])).sum::<f64>() / f64::from(image.width * image.height)
}

/// How far neighbouring pixels are apart: small where fine detail is missing.
fn detail(image: &PixelImage) -> f64 {
    let level: Vec<f64> = image.rgba.chunks(4).map(|p| f64::from(p[0])).collect();
    level.windows(3).map(|p| (p[0] - p[2]).abs()).sum::<f64>() / level.len() as f64
}

/// The pixels of `whole` that `part` shows.
fn cut(whole: &RegionImage, part: &RegionImage) -> Vec<u8> {
    let width = whole.image.width as usize;
    let x = (part.left * width as f64).round() as usize;
    let y = (part.top * f64::from(whole.image.height)).round() as usize;
    (y..y + part.image.height as usize).flat_map(|row| whole.image.rgba[(row * width + x) * 4..][..part.image.width as usize * 4].to_vec()).collect()
}

#[test]
fn a_region_is_that_part_of_the_photo_pixel_for_pixel() {
    let dir = Scratch::new();
    let editor = open(&dir, 4.0);
    let photo = import(&editor, &dir, WIDE);
    run(&editor, photo, "develop.set", json!({"values": {"light.exposure": 0.4, "vignette.amount": -60.0}}));
    let whole = editor.render_region(request(photo, [0.0, 0.0, 1.0, 1.0], 4096, 4096)).unwrap();
    assert_eq!((whole.image.width, whole.image.height), WIDE);
    let part = editor.render_region(request(photo, [0.4, 0.3, 0.6, 0.8], 720, 600)).unwrap();
    assert_eq!((part.image.width, part.image.height, part.reduced), (720, 600, false));
    assert_eq!([part.left, part.top, part.right, part.bottom], [0.4, 0.3, 0.6, 0.8]);
    assert!(part.image.rgba == cut(&whole, &part));
}

/// Clarity reads far around a pixel: without a margin the region would not match the picture around it.
#[test]
fn a_region_with_clarity_looks_like_the_whole_photo_there() {
    let dir = Scratch::new();
    let editor = open(&dir, 4.0);
    let photo = import(&editor, &dir, (1200, 800));
    run(&editor, photo, "develop.set", json!({"values": {"effects.clarity": 80.0}}));
    let whole = editor.render_region(request(photo, [0.0, 0.0, 1.0, 1.0], 4096, 4096)).unwrap();
    // begins right beside the brighter corners' edge
    let part = editor.render_region(request(photo, [0.505, 0.505, 0.7, 0.7], 4096, 4096)).unwrap();
    let apart = part.image.rgba.iter().zip(cut(&whole, &part)).map(|(a, b)| a.abs_diff(b)).max();
    assert!(apart.is_some_and(|a| a <= 3), "{apart:?}");
}

#[test]
fn a_region_fits_its_box_and_is_never_enlarged() {
    let dir = Scratch::new();
    let editor = open(&dir, 4.0);
    let photo = import(&editor, &dir, (301, 203));
    for (edges, max_width, max_height) in [
        ([0.1, 0.2, 0.9, 0.7], 100, 100),
        ([0.333, 0.333, 0.334, 0.334], 500, 500),
        ([-0.2, 0.0, 1.3, 1.0], 9000, 9000),
        ([0.999, 0.0, 1.0, 1.0], 7, 9),
    ] {
        let part = editor.render_region(request(photo, edges, max_width, max_height)).unwrap();
        let (width, height) = (part.image.width, part.image.height);
        assert!((1..=max_width.min(301)).contains(&width) && (1..=max_height.min(203)).contains(&height), "{edges:?}: {width}x{height}");
        assert_eq!(part.image.rgba.len(), width as usize * height as usize * 4);
        assert!(0.0 <= part.left && part.left < part.right && part.right <= 1.0 && 0.0 <= part.top && part.top < part.bottom && part.bottom <= 1.0);
        assert!((part.left - edges[0].max(0.0)).abs() < 1.0 / f64::from(width), "{edges:?}: {}", part.left);
        assert!(!part.reduced);
    }
}

#[test]
fn a_region_follows_the_crop_and_the_turns_and_before_keeps_them() {
    let dir = Scratch::new();
    let editor = open(&dir, 4.0);
    let photo = import(&editor, &dir, (1200, 800));
    run(&editor, photo, "crop.set", json!({"rect": [0.0, 0.0, 0.75, 1.0]}));
    run(&editor, photo, "photo.rotateRight", json!({}));
    let info = editor.photo(photo).unwrap();
    assert_eq!((info.output_width, info.output_height), (800, 900));
    let added = preview(&editor, photo, 900, false);
    run(&editor, photo, "develop.set", json!({"control": "light.exposure", "value": 1.0}));
    assert_eq!((info.width, info.height), (1200, 800));

    let quarter = |edges, before| mean(&editor.render_region(RegionRequest { before, ..request(photo, edges, 900, 900) }).unwrap().image);
    // turned right, the photo's dark top left corner is at the top right
    let (top_left, top_right) = ([0.0, 0.0, 0.4, 0.4], [0.6, 0.0, 1.0, 0.4]);
    assert!(quarter(top_right, true) + 50.0 < quarter(top_left, true));
    assert!(quarter(top_right, true) + 10.0 < quarter(top_right, false));

    assert!(preview(&editor, photo, 900, true) == added);
    assert!(preview(&editor, photo, 900, false) != added);
    let whole = editor.render_region(RegionRequest { before: true, ..request(photo, [0.0, 0.0, 1.0, 1.0], 900, 900) }).unwrap();
    assert!(whole.image == added);
}

#[test]
fn too_little_memory_gives_less_detail_instead_of_an_error() {
    let dir = Scratch::new();
    let photo = import(&open(&dir, 4.0), &dir, WIDE);
    let part = |editor: &Editor, max| editor.render_region(request(photo, [0.4, 0.4, 0.5, 0.6], max, max)).unwrap();
    let full = part(&open(&dir, 4.0), 360);
    let editor = open(&dir, 0.25);
    let less = part(&editor, 360);
    assert!(!full.reduced && less.reduced);
    assert!(less.image.width < full.image.width && less.image.width > full.image.width / 2);
    assert!(detail(&less.image) < detail(&full.image) / 2.0);
    assert!((less.left - full.left).abs() < 0.001 && (less.right - full.right).abs() < 0.001);
    // what a preview can show is not less than was asked for
    assert!(!part(&editor, 200).reduced);
}

#[test]
fn a_region_beside_an_export_makes_do_with_less() {
    let dir = Scratch::new();
    let editor = open(&dir, 4.0);
    let photo = import(&editor, &dir, WIDE);
    let part = || editor.render_region(request(photo, [0.4, 0.4, 0.5, 0.6], 360, 360)).unwrap();
    {
        let _export = editor.exports.lock().unwrap();
        assert!(part().reduced);
    }
    assert!(!part().reduced);
}

#[test]
fn a_photo_whose_file_is_gone_or_broken_is_an_error_with_any_memory() {
    let dir = Scratch::new();
    let (photo, file) = {
        let editor = open(&dir, 4.0);
        let photo = import(&editor, &dir, WIDE);
        (photo, stored(&editor, photo))
    };
    for broken in [true, false] {
        if broken {
            std::fs::write(&file, b"\x89PNG\r\n\x1a\nnothing").unwrap();
        } else {
            std::fs::remove_file(&file).unwrap();
        }
        for gigabytes in [0.25, 4.0] {
            let result = open(&dir, gigabytes).render_region(request(photo, [0.4, 0.4, 0.5, 0.6], 360, 360));
            assert!(matches!(result, Err(EditorError::Corrupt(_))), "broken: {broken}, {gigabytes} GB: {:?}", result.map(|r| r.reduced));
        }
    }
}

#[test]
fn an_empty_region_or_an_unknown_photo_is_an_invalid_request() {
    let dir = Scratch::new();
    let editor = open(&dir, 4.0);
    let photo = import(&editor, &dir, (64, 48));
    let whole = [0.0, 0.0, 1.0, 1.0];
    for request in [
        request(photo, [0.5, 0.0, 0.5, 1.0], 10, 10),
        request(photo, [0.6, 0.0, 0.5, 1.0], 10, 10),
        request(photo, [1.1, 0.0, 1.2, 1.0], 10, 10),
        request(photo, [f64::NAN, 0.0, 1.0, 1.0], 10, 10),
        request(photo, [0.0, 0.0, 1.0, f64::NAN], 10, 10),
        request(photo, whole, 0, 10),
        request(photo, whole, 10, 0),
        request(photo + 1, whole, 10, 10),
    ] {
        let result = editor.render_region(request.clone());
        assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "{request:?}");
    }
}

/// What a region holds while it renders must not be what an edit or a preview waits for.
#[test]
fn edits_and_previews_do_not_wait_for_a_region() {
    let dir = Scratch::new();
    let editor = open(&dir, 4.0);
    let photo = import(&editor, &dir, (64, 48));
    let _region = (editor.regions.lock().unwrap(), editor.exports.lock().unwrap());
    let (done, waiting) = std::sync::mpsc::channel();
    let other = editor.clone();
    std::thread::spawn(move || {
        run(&other, photo, "develop.set", json!({"control": "light.exposure", "value": 1.0}));
        preview(&other, photo, 64, false);
        other.controls(photo).unwrap();
        done.send(()).unwrap();
    });
    waiting.recv_timeout(std::time::Duration::from_secs(60)).unwrap();
}
