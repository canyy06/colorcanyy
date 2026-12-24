//! Each photo's own history: what adds a step to it, and that stepping through it leaves the other photos alone.

use crate::delete_security_tests::import;
use crate::tests::Scratch;
use crate::{Editor, EditorError};
use lightcraft_engine::catalog::PhotoId;
use lightcraft_engine::develop::DevelopSettings;
use serde_json::{Value, json};
use std::sync::Arc;

fn exec(editor: &Editor, photo: Option<u64>, command: &str, params: Value) -> Result<Value, EditorError> {
    editor.execute(photo, command.into(), params.to_string()).map(|answer| serde_json::from_str(&answer).unwrap())
}

fn run(editor: &Editor, photo: u64, command: &str, params: Value) -> Value {
    exec(editor, Some(photo), command, params).unwrap()
}

fn set(editor: &Editor, photo: u64, control: &str, value: f64) {
    run(editor, photo, "develop.set", json!({"control": control, "value": value}));
}

/// The labels and the cursor.
fn history(editor: &Editor, photo: u64) -> (Value, Value) {
    let list = run(editor, photo, "history.list", json!({}));
    (list["history"].clone(), list["cursor"].clone())
}

fn develop(editor: &Editor, photo: u64) -> Arc<DevelopSettings> {
    editor.session.lock().unwrap().catalog.photo(PhotoId(photo)).unwrap().develop.clone()
}

/// Two photos, the first with edits of several kinds, copied.
fn copied(dir: &Scratch) -> (Arc<Editor>, u64, u64) {
    let editor = dir.open();
    let a = import(&editor, dir, "a.png", 1);
    let b = import(&editor, dir, "b.png", 2);
    set(&editor, a, "light.exposure", 0.7);
    set(&editor, a, "wb.temp", 12.0);
    set(&editor, a, "effects.clarity", 33.0);
    run(&editor, a, "develop.copy", json!({}));
    (editor, a, b)
}

#[test]
fn a_paste_that_changes_nothing_adds_no_step() {
    let dir = Scratch::new();
    let (editor, a, b) = copied(&dir);
    let before = history(&editor, a);
    assert_eq!(run(&editor, a, "develop.paste", json!({}))["changed"], 0);
    assert_eq!(history(&editor, a), before);

    assert_eq!(run(&editor, b, "develop.paste", json!({}))["changed"], 1);
    assert_eq!(develop(&editor, b).light.exposure, 0.7);
    let once = history(&editor, b);
    assert_eq!(run(&editor, b, "develop.paste", json!({}))["changed"], 0);
    assert_eq!(run(&editor, b, "develop.paste", json!({"groups": ["light"]}))["changed"], 0);
    assert_eq!(history(&editor, b), once);
}

#[test]
fn a_paste_onto_several_photos_adds_a_step_only_where_it_changes_something() {
    let dir = Scratch::new();
    let (editor, a, b) = copied(&dir);
    let before = history(&editor, a);
    assert_eq!(exec(&editor, None, "develop.paste", json!({"ids": [a, b]})).unwrap()["changed"], 1);
    assert_eq!(history(&editor, a), before);
    assert_eq!(develop(&editor, b).light.exposure, 0.7);
}

#[test]
fn a_paste_of_one_group_changes_only_that_group() {
    let dir = Scratch::new();
    let (editor, _, b) = copied(&dir);
    assert_eq!(run(&editor, b, "develop.paste", json!({"groups": ["effects"]}))["changed"], 1);
    assert_eq!((develop(&editor, b).effects.clarity, develop(&editor, b).light.exposure), (33.0, 0.0));
}

#[test]
fn a_paste_without_a_copy_or_with_an_unknown_group_is_refused() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    assert!(matches!(exec(&editor, Some(a), "develop.paste", json!({})), Err(EditorError::InvalidRequest(_))));
    run(&editor, a, "develop.copy", json!({}));
    let unknown = exec(&editor, Some(a), "develop.paste", json!({"groups": ["nothing"]}));
    assert!(matches!(unknown, Err(EditorError::InvalidRequest(_))), "{unknown:?}");
}

/// A paste that changes nothing must not cut off the steps the user went back from either.
#[test]
fn an_empty_paste_keeps_the_steps_that_can_be_redone() {
    let dir = Scratch::new();
    let (editor, a, _) = copied(&dir);
    set(&editor, a, "light.contrast", 20.0);
    let steps = history(&editor, a).0;
    let last_copied = steps.as_array().unwrap().len() - 2;
    run(&editor, a, "history.restore", json!({"index": last_copied}));
    run(&editor, a, "develop.paste", json!({}));
    assert_eq!(history(&editor, a), (steps, json!(last_copied)));
}
