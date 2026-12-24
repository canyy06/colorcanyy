//! What the app is told when the catalog cannot be written: `NotSaved` means the change is there and waits for the disk.

use crate::delete_security_tests::{Flaky, ids, import, originals, png};
use crate::tests::Scratch;
use crate::{Editor, EditorError};
use lightcraft_engine::catalog::{MemStore, PhotoId};
use lightcraft_engine::library::LibraryStores;
use serde_json::{Value, json};
use std::sync::Arc;
use std::sync::atomic::Ordering;

/// A library whose catalog stops taking writes once `fail` is set.
fn flaky_library(dir: &Scratch) -> (Arc<Editor>, Flaky) {
    let editor = dir.open();
    let store = Flaky::default();
    let stores = LibraryStores { dir: "flaky".into(), catalog: Box::new(store.clone()), files: Box::new(MemStore::new()), on_disk: false };
    editor.session.lock().unwrap().open_library_in(stores, false).unwrap();
    (editor, store)
}

fn exec(editor: &Editor, photo: u64, command: &str, params: Value) -> Result<String, EditorError> {
    editor.execute(Some(photo), command.into(), params.to_string())
}

fn exposure(editor: &Editor, photo: u64) -> f64 {
    let session = editor.session.lock().unwrap();
    session.catalog.photo(PhotoId(photo)).unwrap().develop.light.exposure
}

/// Two photos, with an unfinished drag on the first and a disk that is full from then on.
fn drag_then_full_disk(dir: &Scratch) -> (Arc<Editor>, Flaky, u64, u64) {
    let (editor, store) = flaky_library(dir);
    let a = import(&editor, dir, "a.png", 1);
    let b = import(&editor, dir, "b.png", 2);
    exec(&editor, a, "develop.beginInteraction", json!({"label": "Exposure"})).unwrap();
    exec(&editor, a, "develop.set", json!({"control": "light.exposure", "value": 1.0})).unwrap();
    store.fail.store(true, Ordering::SeqCst);
    (editor, store, a, b)
}

#[test]
fn an_import_that_cannot_be_written_is_undone_and_not_called_unsaved() {
    let dir = Scratch::new();
    let (editor, store) = flaky_library(&dir);
    store.fail.store(true, Ordering::SeqCst);
    let path = dir.path().join("a.png");
    std::fs::write(&path, png(1)).unwrap();
    let result = editor.import_photo(path.to_str().unwrap().into());
    assert!(matches!(result, Err(EditorError::Internal(_))), "{result:?}");
    assert!(ids(&editor).is_empty());

    store.fail.store(false, Ordering::SeqCst);
    let again = editor.import_photo(path.to_str().unwrap().into()).unwrap();
    assert!(!again.already_in_library && originals(&dir).exists());
}

#[test]
fn a_command_still_runs_when_the_drag_it_ends_cannot_be_written() {
    let dir = Scratch::new();
    let (editor, store, a, b) = drag_then_full_disk(&dir);
    let result = exec(&editor, b, "develop.set", json!({"control": "light.exposure", "value": 2.0}));
    assert!(matches!(result, Err(EditorError::NotSaved(_))), "{result:?}");
    assert_eq!((exposure(&editor, a), exposure(&editor, b)), (1.0, 2.0));

    store.fail.store(false, Ordering::SeqCst);
    exec(&editor, b, "history.list", json!({})).unwrap();
    assert!(editor.session.lock().unwrap().unsaved().is_none());
}

#[test]
fn a_command_that_changes_nothing_reports_the_unsaved_drag_it_ended() {
    let dir = Scratch::new();
    let (editor, _store, _a, b) = drag_then_full_disk(&dir);
    let result = exec(&editor, b, "history.list", json!({}));
    assert!(matches!(result, Err(EditorError::NotSaved(_))), "{result:?}");
    // the drag has ended, so the answer is there on the next call
    exec(&editor, b, "history.list", json!({})).unwrap();
}

#[test]
fn a_refused_command_says_so_even_when_the_drag_it_ended_is_unsaved() {
    let dir = Scratch::new();
    let (editor, _store, _a, b) = drag_then_full_disk(&dir);
    let result = exec(&editor, b, "develop.set", json!({"control": "no.such.control", "value": 2.0}));
    assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "{result:?}");
}
