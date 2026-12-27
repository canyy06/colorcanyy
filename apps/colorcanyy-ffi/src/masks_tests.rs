//! Masks: showing one in red, naming one, and taking a part out of one.

use crate::delete_security_tests::import;
use crate::tests::Scratch;
use crate::{Editor, EditorError, PixelImage, PreviewRequest, RegionRequest};
use serde_json::{Value, json};
use std::sync::Arc;

fn exec(editor: &Editor, photo: u64, command: &str, params: Value) -> Result<Value, EditorError> {
    editor.execute(Some(photo), command.into(), params.to_string()).map(|answer| serde_json::from_str(&answer).unwrap())
}

/// A photo with a linear mask over its upper part; the id of the mask.
fn masked(dir: &Scratch) -> (Arc<Editor>, u64, u32) {
    let editor = dir.open();
    let photo = import(&editor, dir, "a.png", 1);
    let answer = exec(&editor, photo, "mask.add", json!({"kind": "linear", "start": [0.5, 0.4], "end": [0.5, 0.6]})).unwrap();
    let mask = answer["activeMask"].as_u64().unwrap() as u32;
    (editor, photo, mask)
}

fn masks(editor: &Editor, photo: u64) -> Value {
    exec(editor, photo, "develop.get", json!({})).unwrap()["masks"].clone()
}

fn preview(editor: &Editor, photo_id: u64, draft: bool, mask_overlay: Option<u32>) -> PixelImage {
    editor
        .render_preview(PreviewRequest { photo_id, max_width: 8, max_height: 8, draft, before: false, mask_overlay, preset: None, stamp: None })
        .unwrap()
}

/// How far one row moved towards red.
fn reddened(with: &PixelImage, without: &PixelImage, row: usize) -> i32 {
    let red = |image: &PixelImage| -> i32 {
        image.rgba.chunks(4).skip(row * 8).take(8).map(|p| 2 * i32::from(p[0]) - i32::from(p[1]) - i32::from(p[2])).sum()
    };
    red(with) - red(without)
}

#[test]
fn a_mask_shows_in_red_where_it_selects() {
    let dir = Scratch::new();
    let (editor, photo, mask) = masked(&dir);
    for draft in [false, true] {
        let without = preview(&editor, photo, draft, None);
        let with = preview(&editor, photo, draft, Some(mask));
        assert!(reddened(&with, &without, 0) > 500, "{}", reddened(&with, &without, 0));
        assert_eq!(reddened(&with, &without, 7), 0);
        // the red is never kept as the photo's own picture
        assert!(preview(&editor, photo, draft, None) == without);
    }
    let region = |mask_overlay| {
        let whole = RegionRequest {
            photo_id: photo,
            left: 0.0,
            top: 0.0,
            right: 1.0,
            bottom: 1.0,
            max_width: 8,
            max_height: 8,
            before: false,
            draft: false,
            mask_overlay,
            preset: None,
            stamp: None,
        };
        editor.render_region(whole).unwrap().image
    };
    assert!(reddened(&region(Some(mask)), &region(None), 0) > 500);
}

#[test]
fn a_mask_that_is_gone_or_empty_shows_the_photo_as_it_is() {
    let dir = Scratch::new();
    let (editor, photo, mask) = masked(&dir);
    let empty = exec(&editor, photo, "mask.add", json!({"kind": "brush"})).unwrap()["activeMask"].as_u64().unwrap() as u32;
    // it would be `mask` if its upper half were dropped
    assert!(preview(&editor, photo, false, Some((1 << 16) + mask)) == preview(&editor, photo, false, None));
    exec(&editor, photo, "mask.delete", json!({"id": mask})).unwrap();
    let without = preview(&editor, photo, false, None);
    for id in [empty, mask, u32::MAX] {
        assert!(preview(&editor, photo, false, Some(id)) == without, "mask {id}");
    }
}

#[test]
fn a_mask_gets_a_trimmed_name_and_never_an_empty_one() {
    let dir = Scratch::new();
    let (editor, photo, mask) = masked(&dir);
    exec(&editor, photo, "mask.rename", json!({"id": mask, "name": "  Gökyüzü "})).unwrap();
    assert_eq!(masks(&editor, photo)[0]["name"], "Gökyüzü");
    exec(&editor, photo, "history.previous", json!({})).unwrap();
    assert_eq!(masks(&editor, photo)[0]["name"], "Mask 1");

    let longest = "ğ".repeat(100);
    exec(&editor, photo, "mask.rename", json!({"id": mask, "name": longest})).unwrap();
    for name in [json!(""), json!(" \n"), json!("ğ".repeat(101)), json!(5), Value::Null] {
        let result = exec(&editor, photo, "mask.rename", json!({"id": mask, "name": name}));
        assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "{name}: {result:?}");
    }
    assert!(matches!(exec(&editor, photo, "mask.add", json!({"kind": "sky", "name": " "})), Err(EditorError::InvalidRequest(_))));
    assert_eq!(masks(&editor, photo).as_array().unwrap().len(), 1);
    assert_eq!(masks(&editor, photo)[0]["name"], json!(longest));
}

#[test]
fn a_part_is_taken_out_of_a_mask_and_the_last_one_takes_the_mask_along() {
    let dir = Scratch::new();
    let (editor, photo, mask) = masked(&dir);
    exec(&editor, photo, "mask.addComponent", json!({"id": mask, "op": "subtract", "kind": "radial"})).unwrap();
    let delete = |component: u32| exec(&editor, photo, "mask.component", json!({"id": mask, "component": component, "action": "delete"}));
    assert!(matches!(delete(2), Err(EditorError::InvalidRequest(_))));
    delete(1).unwrap();
    assert_eq!(masks(&editor, photo)[0]["components"].as_array().unwrap().len(), 1);
    delete(0).unwrap();
    assert_eq!(masks(&editor, photo).as_array().map_or(0, Vec::len), 0);
}
