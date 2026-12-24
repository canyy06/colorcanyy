//! What an import must refuse, and what it must leave behind when it does: nothing.

use crate::tests::Scratch;
use crate::{Editor, EditorError, ImportResult, limits};
use lightcraft_codecs::{ChromaSubsampling, EncodeImage, EncodeMeta, Samples, encode_jpeg, encode_png};
use lightcraft_engine::catalog::{PhotoId, Source};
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
fn source(dir: &Scratch, name: &str, bytes: &[u8]) -> PathBuf {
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
    assert!(4000 * 4000 > limits::max_pixels(RAM));
    let result = import(&editor, &source(&dir, "huge.jpg", &bytes));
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
