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

#[test]
fn undo_and_redo_touch_only_the_named_photo() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let b = import(&editor, &dir, "b.png", 2);
    set(&editor, a, "light.exposure", 1.0);
    set(&editor, b, "light.exposure", 2.0);
    exec(&editor, None, "album.create", json!({"name": "Holiday"})).unwrap();
    let c = import(&editor, &dir, "c.png", 3);
    let (b_before, b_history) = (develop(&editor, b), history(&editor, b));

    // the newest changes are the import, the album and the edit of b: none of them is what goes back
    run(&editor, a, "history.previous", json!({}));
    assert_eq!(develop(&editor, a).light.exposure, 0.0);
    // with no step left that way nothing happens
    let first = history(&editor, a);
    assert_eq!(run(&editor, a, "history.previous", json!({})), Value::Null);
    assert_eq!((develop(&editor, a).light.exposure, history(&editor, a)), (0.0, first));
    run(&editor, a, "history.next", json!({}));
    assert_eq!(develop(&editor, a).light.exposure, 1.0);
    let last = history(&editor, a);
    assert_eq!(run(&editor, a, "history.next", json!({})), Value::Null);
    assert_eq!((develop(&editor, a).light.exposure, history(&editor, a)), (1.0, last));

    assert_eq!((develop(&editor, b), history(&editor, b)), (b_before, b_history));
    let session = editor.session.lock().unwrap();
    assert!(session.catalog.photo(PhotoId(c)).is_some_and(|p| p.in_library()));
    assert_eq!(session.catalog.albums().count(), 1);
}

#[test]
fn a_photo_without_edits_has_nothing_to_undo_or_redo() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    for command in ["history.previous", "history.next"] {
        assert_eq!(run(&editor, a, command, json!({})), Value::Null);
    }
    assert!(!editor.photo(a).unwrap().edited);
}

#[test]
fn undo_in_a_drag_ends_it_and_takes_it_back() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    run(&editor, a, "develop.beginInteraction", json!({"label": "Exposure"}));
    set(&editor, a, "light.exposure", 1.0);
    run(&editor, a, "history.previous", json!({}));
    assert_eq!(develop(&editor, a).light.exposure, 0.0);
    run(&editor, a, "history.next", json!({}));
    assert_eq!(develop(&editor, a).light.exposure, 1.0);
}

#[test]
fn undo_does_not_bring_back_a_deleted_photo() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let b = import(&editor, &dir, "b.png", 2);
    set(&editor, a, "light.exposure", 1.0);
    editor.delete_photos(vec![b]).unwrap();
    run(&editor, a, "history.previous", json!({}));
    assert_eq!(editor.photos().unwrap().iter().map(|p| p.id).collect::<Vec<_>>(), [a]);
}

#[test]
fn every_kind_of_edit_is_one_step_and_goes_back_whole() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let preset = {
        let session = editor.session.lock().unwrap();
        session.presets.iter().next().unwrap().id.clone()
    };
    let edits: [(&str, &[(&str, Value)]); 6] = [
        (
            "drag",
            &[
                ("develop.beginInteraction", json!({"label": "Exposure"})),
                ("develop.set", json!({"control": "light.exposure", "value": 0.5})),
                ("develop.set", json!({"control": "light.exposure", "value": 1.0})),
                ("develop.endInteraction", json!({})),
            ],
        ),
        ("preset", &[("preset.apply", json!({"id": preset}))]),
        ("crop", &[("crop.set", json!({"rect": [0.0, 0.0, 0.5, 0.5]}))]),
        ("rotation", &[("photo.rotateRight", json!({}))]),
        ("mask", &[("mask.add", json!({"kind": "linear"}))]),
        ("spot", &[("spot.add", json!({"points": [[0.4, 0.4]], "size": 0.1}))]),
    ];
    let steps = || history(&editor, a).0.as_array().unwrap().len();
    for (kind, commands) in edits {
        let (before, count) = (develop(&editor, a), steps());
        for (command, params) in commands {
            run(&editor, a, command, params.clone());
        }
        let after = develop(&editor, a);
        assert_ne!(after, before, "{kind}");
        // the first edit also lists the state the photo came in with
        assert_eq!(steps(), count.max(1) + 1, "{kind}");
        run(&editor, a, "history.previous", json!({}));
        assert_eq!(develop(&editor, a), before, "{kind}");
        run(&editor, a, "history.next", json!({}));
        assert_eq!(develop(&editor, a), after, "{kind}");
    }
}

#[test]
fn undo_still_works_after_the_app_was_closed() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    set(&editor, a, "light.exposure", 1.0);
    drop(editor);
    let editor = dir.open();
    run(&editor, a, "history.previous", json!({}));
    assert_eq!(develop(&editor, a).light.exposure, 0.0);
}
