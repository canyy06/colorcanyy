//! What the app must not be able to do through `execute`, and which photos a command may touch.

use crate::tests::Scratch;
use crate::{Editor, EditorError};
use lightcraft_codecs::{EncodeImage, EncodeMeta, Samples, encode_png};
use lightcraft_engine::catalog::PhotoId;
use serde_json::{Value, json};

/// Two small photos with different content, added straight through the engine; returns their ids.
fn two_photos(dir: &Scratch, editor: &Editor) -> (u64, u64) {
    let paths: Vec<String> = [40u8, 200]
        .into_iter()
        .enumerate()
        .map(|(i, shade)| {
            let pixels = vec![shade; 16 * 12 * 4];
            let png = encode_png(&EncodeImage { width: 16, height: 12, channels: 4, samples: Samples::U8(&pixels) }, &EncodeMeta::default()).unwrap();
            let path = dir.path().join(format!("photo{i}.png"));
            std::fs::write(&path, png).unwrap();
            path.to_str().unwrap().into()
        })
        .collect();
    let report = editor.session.lock().unwrap().execute("library.import", &json!({ "paths": paths })).unwrap();
    let ids: Vec<u64> = report["imported"].as_array().unwrap().iter().filter_map(Value::as_u64).collect();
    assert_eq!(ids.len(), 2, "{report}");
    (ids[0], ids[1])
}

fn exec(editor: &Editor, photo: Option<u64>, command: &str, params: Value) -> Result<String, EditorError> {
    editor.execute(photo, command.into(), params.to_string())
}

#[track_caller]
fn refused(result: Result<String, EditorError>) {
    assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "expected InvalidRequest, got {result:?}");
}

/// Everything an edit can change about a photo.
fn state(editor: &Editor, id: u64) -> String {
    let session = editor.session.lock().unwrap();
    let p = session.catalog.photo(PhotoId(id)).unwrap();
    format!("{:?} {:?} {} {}", p.flag, p.deleted, p.develop.hash64(), p.history.len())
}

#[test]
fn commands_that_delete_import_download_select_or_undo_are_refused() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (a, b) = two_photos(&dir, &editor);
    let before = (state(&editor, a), state(&editor, b));
    for command in [
        "library.import",
        "library.select",
        "library.selectAll",
        "photo.delete",
        "photo.deletePermanently",
        "album.delete",
        "edit.undo",
        "edit.redo",
        "app.gpu",
        "lens.downloadDatabase",
    ] {
        refused(exec(&editor, Some(a), command, json!({ "ids": [a, b], "paths": ["x"], "enabled": true })));
    }
    assert_eq!((state(&editor, a), state(&editor, b)), before);
}

#[test]
fn a_command_that_needs_a_photo_is_refused_without_one() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (a, _) = two_photos(&dir, &editor);
    exec(&editor, Some(a), "develop.set", json!({"control": "light.exposure", "value": 1.0})).unwrap();
    let before = state(&editor, a);
    refused(exec(&editor, None, "develop.set", json!({"control": "light.exposure", "value": -2.0})));
    refused(exec(&editor, None, "develop.set", json!({"control": "light.exposure", "value": -2.0, "ids": [a]})));
    refused(exec(&editor, None, "history.list", json!({})));
    assert_eq!(state(&editor, a), before);
}

#[test]
fn a_command_for_many_photos_never_falls_back_to_an_earlier_selection() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (a, b) = two_photos(&dir, &editor);
    exec(&editor, Some(a), "photo.rotateLeft", json!({})).unwrap();
    let before = (state(&editor, a), state(&editor, b));
    for params in
        [json!({"flag": "pick"}), json!({"flag": "pick", "ids": []}), json!({"flag": "pick", "ids": null}), json!({"flag": "pick", "id": b})]
    {
        refused(exec(&editor, None, "photo.flag", params));
    }
    assert_eq!((state(&editor, a), state(&editor, b)), before);
}

#[test]
fn a_photo_id_the_library_does_not_have_is_refused() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (a, b) = two_photos(&dir, &editor);
    let before = (state(&editor, a), state(&editor, b));
    refused(exec(&editor, Some(a.max(b) + 1000), "develop.set", json!({"control": "light.exposure", "value": 1.0})));
    refused(exec(&editor, Some(u64::MAX), "photo.flag", json!({"flag": "pick"})));
    assert_eq!((state(&editor, a), state(&editor, b)), before);
}

/// An import leaves both photos selected in the engine: a command for one must not reach the other.
#[test]
fn a_command_for_one_photo_leaves_the_others_alone() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (a, b) = two_photos(&dir, &editor);
    for (one, other) in [(a, b), (b, a)] {
        let before = state(&editor, other);
        exec(&editor, Some(one), "photo.flag", json!({"flag": "pick"})).unwrap();
        exec(&editor, Some(one), "photo.rotateRight", json!({})).unwrap();
        exec(&editor, Some(one), "develop.set", json!({"control": "light.exposure", "value": 1.0})).unwrap();
        assert_eq!(state(&editor, other), before);
        exec(&editor, Some(one), "photo.flag", json!({"flag": "none"})).unwrap();
    }
}

#[test]
fn explicit_ids_work_in_a_library_where_nothing_is_selected_yet() {
    let dir = Scratch::new();
    let (a, b) = two_photos(&dir, &dir.open());
    let editor = dir.open();
    // `develop.reset` refuses an empty selection even with `ids`; it is here to be allowed through.
    exec(&editor, None, "develop.reset", json!({ "ids": [a, b] })).unwrap();
    let before = (state(&editor, a), state(&editor, b));
    exec(&editor, None, "photo.flag", json!({"flag": "pick", "ids": [b]})).unwrap();
    assert_eq!(state(&editor, a), before.0);
    assert_ne!(state(&editor, b), before.1);
}

#[test]
fn a_second_call_for_the_same_photo_does_not_end_a_drag() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (a, _) = two_photos(&dir, &editor);
    exec(&editor, Some(a), "develop.beginInteraction", json!({"label": "Exposure"})).unwrap();
    exec(&editor, Some(a), "develop.set", json!({"control": "light.exposure", "value": 0.5})).unwrap();
    exec(&editor, Some(a), "develop.set", json!({"control": "light.exposure", "value": 1.0})).unwrap();
    assert!(editor.session.lock().unwrap().interaction.is_some());
}

#[test]
fn an_opened_library_renders_on_the_cpu_and_caps_its_disk_cache() {
    let dir = Scratch::new();
    let editor = dir.open();
    let mut session = editor.session.lock().unwrap();
    let gpu = session.execute("app.gpu", &json!({"wait": false})).unwrap();
    assert_eq!(gpu["enabled"], false, "{gpu}");
    assert!(session.cache_bytes() < lightcraft_engine::media::default_disk_cache_bytes(0));
}
