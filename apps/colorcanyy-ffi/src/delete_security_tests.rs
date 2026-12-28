//! What a permanent delete may remove: the named photos, and only their copies under `library/Originals`.

use crate::tests::Scratch;
use crate::{Editor, EditorError, PreviewRequest};
use lightcraft_codecs::{EncodeImage, EncodeMeta, Samples, encode_png};
use lightcraft_engine::catalog::{MemStore, PhotoId, Source, Store};
use lightcraft_engine::library::LibraryStores;
use serde_json::{Value, json};
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};

pub(crate) fn png(seed: u8) -> Vec<u8> {
    let data: Vec<u8> = (0..8u32 * 8 * 4).map(|i| (i % 251) as u8 ^ seed).collect();
    encode_png(&EncodeImage { width: 8, height: 8, channels: 4, samples: Samples::U8(&data) }, &EncodeMeta::default()).unwrap()
}

fn file(path: &Path, seed: u8) -> PathBuf {
    std::fs::create_dir_all(path.parent().unwrap()).unwrap();
    std::fs::write(path, png(seed)).unwrap();
    path.to_path_buf()
}

pub(crate) fn import(editor: &Editor, dir: &Scratch, name: &str, seed: u8) -> u64 {
    let path = file(&dir.path().join("cache").join(name), seed);
    editor.import_photo(path.to_str().unwrap().into()).unwrap().photo.id
}

/// A record the bridge did not make, pointing wherever `path` says.
fn record(editor: &Editor, path: &Path) -> u64 {
    let mut session = editor.session.lock().unwrap();
    let report = session.execute("library.import", &json!({"paths": [path.to_str().unwrap()], "mode": "add"})).unwrap();
    report["imported"].as_array().and_then(|ids| ids.first()).and_then(Value::as_u64).unwrap()
}

pub(crate) fn stored(editor: &Editor, id: u64) -> PathBuf {
    let session = editor.session.lock().unwrap();
    let Source::File { path } = &session.catalog.photo(PhotoId(id)).unwrap().source else { panic!("not a file") };
    PathBuf::from(path)
}

pub(crate) fn originals(dir: &Scratch) -> PathBuf {
    dir.path().join("library").join("Originals")
}

pub(crate) fn ids(editor: &Editor) -> Vec<u64> {
    editor.photos().unwrap().iter().map(|p| p.id).collect()
}

#[test]
fn a_deleted_photo_and_its_copy_are_gone_for_good_and_the_others_stay() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let b = import(&editor, &dir, "b.png", 2);
    let (copy, kept) = (stored(&editor, a), stored(&editor, b));
    editor.delete_photos(vec![a]).unwrap();
    assert!(!copy.exists() && !copy.parent().unwrap().exists());
    assert!(kept.exists() && originals(&dir).exists());
    assert_eq!(ids(&editor), [b]);
    assert!(editor.session.lock().unwrap().catalog.photo(PhotoId(a)).is_none(), "a permanent delete leaves no record in a trash");

    drop(editor);
    let editor = dir.open();
    assert_eq!(ids(&editor), [b]);
}

#[test]
fn a_deleted_photo_does_not_come_back_without_its_file_when_the_app_is_killed() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let copy = stored(&editor, a);
    editor.delete_photos(vec![a]).unwrap();
    // no flush here: the record has to be gone from the disk before its file is
    assert!(!copy.exists() && ids(&dir.open_as_after_a_kill()).is_empty());
}

#[test]
fn one_unknown_id_deletes_nothing() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let copy = stored(&editor, a);
    let result = editor.delete_photos(vec![a, a + 1000]);
    assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "{result:?}");
    assert_eq!(ids(&editor), [a]);
    assert!(copy.exists());
}

#[test]
fn naming_a_photo_twice_deletes_it_once() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let copy = stored(&editor, a);
    editor.delete_photos(vec![a, a]).unwrap();
    assert!(ids(&editor).is_empty() && !copy.exists());
}

#[test]
fn a_file_outside_originals_is_never_removed() {
    let dir = Scratch::new();
    let editor = dir.open();
    // without this folder nothing is ever removed, and Linux cannot resolve the path that climbs out of it
    std::fs::create_dir_all(originals(&dir)).unwrap();
    let outside = file(&dir.path().join("outside").join("o.png"), 1);
    let climbing = file(&dir.path().join("library").join("climb.png"), 2);
    // a folder whose name starts like `Originals` is not inside it
    let sibling = file(&dir.path().join("library").join("Originals-old").join("s.png"), 3);
    let a = record(&editor, &outside);
    let b = record(&editor, &originals(&dir).join("..").join("climb.png"));
    let c = record(&editor, &sibling);
    editor.delete_photos(vec![a, b, c]).unwrap();
    assert!(ids(&editor).is_empty());
    assert!(outside.exists() && climbing.exists() && sibling.exists());
}

#[cfg(unix)]
#[test]
fn a_link_inside_originals_does_not_reach_outside() {
    use std::os::unix::fs::symlink;
    let dir = Scratch::new();
    let editor = dir.open();
    let through_folder = file(&dir.path().join("outside").join("f.png"), 1);
    let through_file = file(&dir.path().join("outside").join("g.png"), 2);
    let linked_folder = originals(&dir).join("linked");
    std::fs::create_dir_all(linked_folder.parent().unwrap().join("h")).unwrap();
    symlink(through_folder.parent().unwrap(), &linked_folder).unwrap();
    let linked_file = originals(&dir).join("h").join("g.png");
    symlink(&through_file, &linked_file).unwrap();
    let a = record(&editor, &linked_folder.join("f.png"));
    let b = record(&editor, &linked_file);
    editor.delete_photos(vec![a, b]).unwrap();
    assert!(through_folder.exists() && through_file.exists());
}

#[test]
fn a_file_another_record_uses_stays_until_the_last_one_goes() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let copy = stored(&editor, a);
    let virtual_copy = {
        let mut session = editor.session.lock().unwrap();
        session.execute("library.select", &json!({"ids": [a]})).unwrap();
        let made = session.execute("photo.virtualCopy", &json!({"ids": [a]})).unwrap();
        made["ids"].as_array().and_then(|ids| ids.first()).and_then(Value::as_u64).unwrap()
    };
    editor.delete_photos(vec![a]).unwrap();
    assert!(copy.exists());
    assert_eq!(ids(&editor), [virtual_copy]);
    editor.delete_photos(vec![virtual_copy]).unwrap();
    assert!(!copy.exists());
}

/// A catalog store whose writes fail while the flag is set, like a full disk.
#[derive(Clone, Default)]
pub(crate) struct Flaky {
    files: MemStore,
    pub(crate) fail: Arc<AtomicBool>,
    /// Only waiting for the writes fails, as when the log's own thread took a record and then met a full disk.
    pub(crate) fail_flush: Arc<AtomicBool>,
}

impl Flaky {
    fn check(&self) -> std::io::Result<()> {
        if self.fail.load(Ordering::SeqCst) { Err(std::io::Error::other("disk full")) } else { Ok(()) }
    }
}

impl Store for Flaky {
    fn read(&mut self, name: &str) -> std::io::Result<Option<Vec<u8>>> {
        self.files.read(name)
    }
    fn write_atomic(&mut self, name: &str, data: &[u8]) -> std::io::Result<()> {
        self.check()?;
        self.files.write_atomic(name, data)
    }
    fn append(&mut self, name: &str, data: &[u8]) -> std::io::Result<()> {
        self.check()?;
        self.files.append(name, data)
    }
    fn truncate(&mut self, name: &str, len: u64) -> std::io::Result<()> {
        self.files.truncate(name, len)
    }
    fn flush(&mut self) -> std::io::Result<()> {
        if self.fail_flush.load(Ordering::SeqCst) { Err(std::io::Error::other("disk full")) } else { Ok(()) }
    }
    fn describe(&self) -> String {
        "flaky".into()
    }
}

#[test]
fn a_delete_that_cannot_be_written_keeps_the_file() {
    let dir = Scratch::new();
    let editor = dir.open();
    let store = Flaky::default();
    let stores = LibraryStores { dir: "flaky".into(), catalog: Box::new(store.clone()), files: Box::new(MemStore::new()), on_disk: false };
    editor.session.lock().unwrap().open_library_in(stores, false).unwrap();
    let a = import(&editor, &dir, "a.png", 1);
    let copy = stored(&editor, a);
    store.fail.store(true, Ordering::SeqCst);
    let result = editor.delete_photos(vec![a]);
    assert!(matches!(result, Err(EditorError::NotSaved(_))), "{result:?}");
    assert!(copy.exists(), "after a restart the record is back and needs its file");
}

/// The app keys its thumbnail cache on the id and the edit revision, which is the same for every unedited photo.
#[test]
fn a_new_photo_never_takes_the_id_of_a_deleted_one() {
    let dir = Scratch::new();
    let editor = dir.open();
    let first = import(&editor, &dir, "a.png", 1);
    editor.delete_photos(vec![first]).unwrap();
    let second = import(&editor, &dir, "b.png", 2);
    assert_ne!(first, second);

    editor.delete_photos(vec![second]).unwrap();
    drop(editor);
    let third = import(&dir.open(), &dir, "c.png", 3);
    assert!(third != first && third != second);
}

/// Every file below `dir`.
fn files_in(dir: &Path) -> Vec<PathBuf> {
    let entries = std::fs::read_dir(dir).into_iter().flatten().flatten().map(|e| e.path());
    entries.flat_map(|path| if path.is_dir() { files_in(&path) } else { vec![path] }).collect()
}

fn thumbnails(library: &Path) -> Vec<PathBuf> {
    let mut found: Vec<_> = files_in(&library.join("thumbs")).into_iter().filter(|p| p.extension().is_some_and(|e| e == "lcthumb")).collect();
    found.sort();
    found
}

/// The pictures once there are `count`: the engine writes some of them on a thread of its own.
fn await_thumbnails(library: &Path, count: usize) -> Vec<PathBuf> {
    for _ in 0..500 {
        if thumbnails(library).len() == count {
            break;
        }
        std::thread::sleep(std::time::Duration::from_millis(10));
    }
    let found = thumbnails(library);
    assert_eq!(found.len(), count);
    found
}

/// The files of the library that hold `text`.
fn holding(library: &Path, text: &str) -> Vec<PathBuf> {
    files_in(library).into_iter().filter(|p| std::fs::read(p).is_ok_and(|b| b.windows(text.len()).any(|at| at == text.as_bytes()))).collect()
}

fn command(editor: &Editor, id: u64, command: &str, params: Value) {
    let mut session = editor.session.lock().unwrap();
    session.execute("library.select", &json!({"ids": [id]})).unwrap();
    session.execute(command, &params).unwrap();
}

#[test]
fn a_deleted_photo_leaves_no_small_picture_and_no_record_behind() {
    let dir = Scratch::new();
    let library = dir.path().join("library");
    let editor = dir.open();
    let b = import(&editor, &dir, "b.png", 2);
    let by_import = thumbnails(&library);
    let shown = |id: u64| {
        editor.thumbnail(id, 512).unwrap();
        let request =
            PreviewRequest { photo_id: id, max_width: 8, max_height: 8, draft: false, before: false, mask_overlay: None, preset: None, stamp: None };
        editor.render_preview(request).unwrap();
    };
    shown(b);
    let of_b: Vec<PathBuf> = await_thumbnails(&library, by_import.len() + 2).into_iter().filter(|p| !by_import.contains(p)).collect();

    let a = import(&editor, &dir, "Qzxname.png", 1);
    command(&editor, a, "photo.setMeta", json!({"ids": [a], "city": "Qzxcity", "gps": [41.0151, 28.9795]}));
    shown(a);
    command(&editor, a, "develop.set", json!({"control": "light.exposure", "value": 1.0}));
    shown(a);
    editor.session.lock().unwrap().flush_log().unwrap();
    await_thumbnails(&library, 2 * by_import.len() + 6);
    for text in ["Qzxname", "Qzxcity", "28.9795"] {
        assert!(!holding(&library, text).is_empty(), "{text}: the test looks for the wrong thing");
    }

    editor.delete_photos(vec![a]).unwrap();
    assert_eq!(thumbnails(&library), of_b, "the other photo keeps its own");
    for text in ["Qzxname", "Qzxcity", "28.9795"] {
        assert_eq!(holding(&library, text), Vec::<PathBuf>::new(), "{text}");
    }
    // the cache still takes new ones
    editor.thumbnail(b, 128).unwrap();
    assert_eq!(thumbnails(&library).len(), 3);
}

#[test]
fn a_render_that_ends_after_the_delete_does_not_bring_the_small_picture_back() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let job = editor.session.lock().unwrap().thumb_job(PhotoId(a), 512).unwrap();
    editor.delete_photos(vec![a]).unwrap();
    let _ = job.run();
    assert_eq!(thumbnails(&dir.path().join("library")), Vec::<PathBuf>::new());
}

#[test]
fn the_next_start_finishes_a_delete_that_was_cut_short() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "Qzxname.png", 1);
    let killed = dir.path().join("killed").join("library");
    let name = "ab".repeat(16);
    let picture = killed.join("thumbs").join("ab").join(format!("{name}.lcthumb"));
    std::fs::create_dir_all(picture.parent().unwrap()).unwrap();
    std::fs::write(&picture, b"x").unwrap();
    editor.session.lock().unwrap().flush_log().unwrap();
    drop(dir.open_as_after_a_kill());
    assert!(picture.exists(), "nothing was deleted, so nothing is looked for");

    // the removal is on the disk, and the app ends there
    command(&editor, a, "photo.deletePermanently", json!({"ids": [a]}));
    editor.session.lock().unwrap().flush_log().unwrap();
    let editor = dir.open_as_after_a_kill();
    assert!(ids(&editor).is_empty() && !picture.exists());
    assert_eq!(holding(&killed, "Qzxname"), Vec::<PathBuf>::new());
}
