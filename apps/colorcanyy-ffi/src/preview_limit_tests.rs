//! What a preview request may cost, and what `trim_memory` gives back.

use crate::tests::Scratch;
use crate::{Editor, EditorError, PixelImage, limits};
use lightcraft_codecs::{EncodeImage, EncodeMeta, Samples, encode_png};

fn import(editor: &Editor, dir: &Scratch, width: u32, height: u32) -> u64 {
    let data: Vec<u8> = (0..width * height * 4).map(|i| (i % 251) as u8).collect();
    let png = encode_png(&EncodeImage { width, height, channels: 4, samples: Samples::U8(&data) }, &EncodeMeta::default()).unwrap();
    let path = dir.path().join(format!("{width}x{height}.png"));
    std::fs::write(&path, png).unwrap();
    editor.import_photo(path.to_str().unwrap().into()).unwrap().photo.id
}

fn preview(editor: &Editor, photo_id: u64, max_width: u32, max_height: u32) -> Result<PixelImage, EditorError> {
    editor.render_preview(crate::PreviewRequest {
        photo_id,
        max_width,
        max_height,
        draft: false,
        before: false,
        mask_overlay: None,
        preset: None,
        stamp: None,
    })
}

#[track_caller]
fn assert_whole(image: &PixelImage) {
    assert!(image.width > 0 && image.height > 0);
    assert_eq!(image.rgba.len(), image.width as usize * image.height as usize * 4);
}

#[test]
fn an_empty_box_or_an_unknown_photo_is_an_invalid_request() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import(&editor, &dir, 64, 48);
    for result in [
        preview(&editor, id, 0, 100),
        preview(&editor, id, 100, 0),
        editor.thumbnail(id, 0),
        preview(&editor, id + 1000, 10, 10),
        editor.thumbnail(id + 1000, 128),
    ] {
        assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "{:?}", result.map(|i| (i.width, i.height)));
    }
    editor.delete_photos(vec![id]).unwrap();
    assert!(matches!(preview(&editor, id, 10, 10), Err(EditorError::InvalidRequest(_))));
}

#[test]
fn a_huge_request_is_bounded() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import(&editor, &dir, limits::MAX_PREVIEW_EDGE + 1000, 16);
    let image = preview(&editor, id, u32::MAX, u32::MAX).unwrap();
    assert_whole(&image);
    assert!(image.width <= limits::MAX_PREVIEW_EDGE, "{}", image.width);
    let thumb = editor.thumbnail(id, u32::MAX).unwrap();
    assert_whole(&thumb);
    assert!(thumb.width <= editor.thumbnail(id, 512).unwrap().width);
}

#[test]
fn a_tall_box_does_not_open_a_wide_photo_at_full_size() {
    let dir = Scratch::new();
    let editor = Editor::open(dir.path().to_str().unwrap().into(), 2 << 30).unwrap();
    let id = import(&editor, &dir, 2880, 2640);
    // a QHD+ screen held upright
    let image = preview(&editor, id, 1440, 3000).unwrap();
    assert_eq!((image.width, image.height), (1440, 1320));
    let full_size = |editor: &Editor| editor.session.lock().unwrap().media.usage().2.count;
    assert_eq!(full_size(&editor), 0, "the photo was decoded at full size");
    preview(&editor, id, 3000, 3000).unwrap();
    assert_eq!(full_size(&editor), 1, "the count above shows nothing");
}

#[test]
fn trim_memory_drops_what_was_decoded_and_previews_still_work() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import(&editor, &dir, 200, 150);
    let before = preview(&editor, id, 100, 100).unwrap();
    editor.thumbnail(id, 128).unwrap();
    let held = |editor: &Editor| {
        let session = editor.session.lock().unwrap();
        let (thumbs, previews, full) = session.media.usage();
        (thumbs.count + previews.count + full.count, session.media.rendered.mem_usage().0)
    };
    let (sources, rendered) = held(&editor);
    assert!(sources > 0 && rendered > 0, "nothing was cached, so this shows nothing: {sources} {rendered}");
    editor.trim_memory();
    assert_eq!(held(&editor), (0, 0));
    // the engine may answer from its JPEG on the disk, written by a thread of its own: the same picture, not the same bytes
    let again = preview(&editor, id, 100, 100).unwrap();
    assert_eq!((again.width, again.height), (before.width, before.height));
    let furthest = before.rgba.iter().zip(&again.rgba).map(|(a, b)| a.abs_diff(*b)).max();
    assert!(furthest <= Some(12), "{furthest:?}");
}

#[test]
fn a_preview_that_was_running_during_a_trim_does_not_fill_the_memory_again() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import(&editor, &dir, 200, 150);
    editor.trim_memory();
    let weak = std::sync::Arc::downgrade(&editor);
    {
        let mut session = editor.session.lock().unwrap();
        let load = session.media.file_loader.clone().unwrap();
        session.media.file_loader = Some(std::sync::Arc::new(move |path, edge, with| {
            weak.upgrade().unwrap().trim_memory();
            load(path, edge, with)
        }));
    }
    preview(&editor, id, 100, 100).unwrap();
    let session = editor.session.lock().unwrap();
    let (thumbs, previews, full) = session.media.usage();
    assert_eq!((thumbs.count + previews.count + full.count, session.media.rendered.mem_usage().0), (0, 0));
}
