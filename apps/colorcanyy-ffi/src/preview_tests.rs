//! Ordinary preview tests (refusals, bounds and `trim_memory` are in `preview_limit_tests`).

use crate::tests::Scratch;
use crate::{Editor, PixelImage, PreviewRequest};
use lightcraft_codecs::{EncodeImage, EncodeMeta, Samples, encode_png};
use serde_json::json;

fn import_solid(editor: &Editor, dir: &Scratch, width: u32, height: u32, rgb: [u8; 3]) -> u64 {
    let mut data = Vec::with_capacity(width as usize * height as usize * 4);
    for _ in 0..width * height {
        data.extend_from_slice(&[rgb[0], rgb[1], rgb[2], 255]);
    }
    let png = encode_png(&EncodeImage { width, height, channels: 4, samples: Samples::U8(&data) }, &EncodeMeta::default()).unwrap();
    let path = dir.path().join(format!("{width}x{height}.png"));
    std::fs::write(&path, png).unwrap();
    editor.import_photo(path.to_str().unwrap().into()).unwrap().photo.id
}

fn mean_rgb(image: &PixelImage) -> f64 {
    let sum: u64 = image.rgba.as_chunks::<4>().0.iter().map(|px| u64::from(px[0]) + u64::from(px[1]) + u64::from(px[2])).sum();
    sum as f64 / (image.width as f64 * image.height as f64 * 3.0)
}

#[track_caller]
fn assert_fits(image: &PixelImage, max_width: u32, max_height: u32, src_width: u32, src_height: u32) {
    assert!(image.width > 0 && image.height > 0);
    assert!(image.width <= max_width && image.height <= max_height);
    assert_eq!(image.rgba.len(), image.width as usize * image.height as usize * 4);
    let cross_diff = (i64::from(image.width) * i64::from(src_height) - i64::from(image.height) * i64::from(src_width)).abs();
    assert!(
        cross_diff <= i64::from(src_width.max(src_height)),
        "aspect ratio drifted: {}x{} from {}x{}",
        image.width,
        image.height,
        src_width,
        src_height
    );
}

#[test]
fn preview_fits_the_box_and_keeps_the_aspect_ratio() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (src_w, src_h) = (240, 120);
    let id = import_solid(&editor, &dir, src_w, src_h, [110, 130, 150]);

    let width_limited = editor
        .render_preview(PreviewRequest {
            photo_id: id,
            max_width: 100,
            max_height: 100,
            draft: false,
            before: false,
            mask_overlay: None,
            preset: None,
            stamp: None,
        })
        .unwrap();
    assert_fits(&width_limited, 100, 100, src_w, src_h);
    assert!(width_limited.width > width_limited.height);

    let height_limited = editor
        .render_preview(PreviewRequest {
            photo_id: id,
            max_width: 200,
            max_height: 60,
            draft: false,
            before: false,
            mask_overlay: None,
            preset: None,
            stamp: None,
        })
        .unwrap();
    assert_fits(&height_limited, 200, 60, src_w, src_h);
    assert!(height_limited.width > height_limited.height);
}

#[test]
fn a_small_photo_is_not_enlarged() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import_solid(&editor, &dir, 80, 40, [110, 130, 150]);

    for draft in [false, true] {
        let image = editor
            .render_preview(PreviewRequest {
                photo_id: id,
                max_width: 300,
                max_height: 300,
                draft,
                before: false,
                mask_overlay: None,
                preset: None,
                stamp: None,
            })
            .unwrap();
        assert_fits(&image, 80, 40, 80, 40);
    }
}

#[test]
fn exposure_change_alters_preview_pixels() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import_solid(&editor, &dir, 64, 48, [100, 100, 100]);

    let request =
        PreviewRequest { photo_id: id, max_width: 64, max_height: 48, draft: false, before: false, mask_overlay: None, preset: None, stamp: None };
    let before = editor.render_preview(request.clone()).unwrap();
    editor.execute(Some(id), "develop.set".into(), json!({"control": "light.exposure", "value": 1.5}).to_string()).unwrap();
    let after = editor.render_preview(request).unwrap();

    assert_eq!((after.width, after.height), (before.width, before.height));
    assert_ne!(after.rgba, before.rgba);
    assert!(mean_rgb(&after) > mean_rgb(&before), "positive exposure should brighten pixels");
}

#[test]
fn draft_preview_returns_a_sensible_sized_image() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (src_w, src_h) = (200, 150);
    let id = import_solid(&editor, &dir, src_w, src_h, [90, 120, 140]);

    let image = editor
        .render_preview(PreviewRequest {
            photo_id: id,
            max_width: 120,
            max_height: 120,
            draft: true,
            before: false,
            mask_overlay: None,
            preset: None,
            stamp: None,
        })
        .unwrap();
    assert_fits(&image, 120, 120, src_w, src_h);
    assert!(image.width > image.height);
}
