//! What a photo's sliders show, and that setting a value or a reset gives back exactly that.

use crate::delete_security_tests::import;
use crate::import_tests::dng;
use crate::tests::Scratch;
use crate::{ControlInfo, Editor, EditorError, PreviewRequest};
use lightcraft_engine::catalog::PhotoId;
use serde_json::{Value, json};

fn run(editor: &Editor, photo: u64, command: &str, params: Value) -> Value {
    serde_json::from_str(&editor.execute(Some(photo), command.into(), params.to_string()).unwrap()).unwrap()
}

fn set(editor: &Editor, photo: u64, id: &str, value: f64) {
    run(editor, photo, "develop.set", json!({"control": id, "value": value}));
}

fn control(editor: &Editor, photo: u64, id: &str) -> ControlInfo {
    editor.controls(photo).unwrap().into_iter().find(|c| c.id == id).unwrap()
}

fn pixels(editor: &Editor, photo_id: u64) -> Vec<u8> {
    editor
        .render_preview(PreviewRequest {
            photo_id,
            max_width: 64,
            max_height: 64,
            draft: false,
            before: false,
            mask_overlay: None,
            preset: None,
            stamp: None,
        })
        .unwrap()
        .rgba
}

/// A raw photo whose camera read this as neutral.
fn import_raw(editor: &Editor, dir: &Scratch, name: &str, neutral: [f64; 3]) -> u64 {
    let path = dir.path().join(name);
    std::fs::write(&path, dng(64, 48, neutral)).unwrap();
    editor.import_photo(path.to_str().unwrap().into()).unwrap().photo.id
}

const DAYLIGHT: [f64; 3] = [0.5, 1.0, 0.7];

#[test]
fn every_white_balance_value_comes_back_as_it_was_set() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    for id in ["wb.temp", "wb.tint"] {
        let c = control(&editor, photo, id);
        assert_eq!((c.min, c.max, c.default_value, c.value), (-100.0, 100.0, 0.0, 0.0), "{id}");
        for value in -100..=100 {
            set(&editor, photo, id, f64::from(value));
            assert_eq!(control(&editor, photo, id).value, f64::from(value), "{id}");
        }
    }
    let raw = import_raw(&editor, &dir, "b.dng", DAYLIGHT);
    let temp = control(&editor, raw, "wb.temp");
    assert!(temp.min > 1000.0 && temp.max > 40000.0, "{temp:?}");
    for (id, value) in [("wb.temp", 5550.0), ("wb.tint", -120.0)] {
        set(&editor, raw, id, value);
        assert_eq!(control(&editor, raw, id).value, value);
    }
}

#[test]
fn a_higher_temperature_is_warmer_on_every_photo() {
    let dir = Scratch::new();
    let editor = dir.open();
    for photo in [import(&editor, &dir, "a.png", 1), import_raw(&editor, &dir, "b.dng", DAYLIGHT)] {
        let warmth = |value| {
            set(&editor, photo, "wb.temp", value);
            pixels(&editor, photo).chunks(4).map(|p| i64::from(p[0]) - i64::from(p[2])).sum::<i64>()
        };
        let temp = control(&editor, photo, "wb.temp");
        let cool = (temp.min + temp.default_value) / 2.0;
        assert!(warmth(cool) < warmth(temp.default_value));
        assert!(warmth(temp.default_value) < warmth(temp.default_value + (temp.default_value - cool)));
    }
}

/// The last raw is shot in light whose white balance lies past the ends of the sliders.
#[test]
fn setting_the_default_values_brings_back_the_photo_as_it_was_added() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photos =
        [import(&editor, &dir, "a.png", 1), import_raw(&editor, &dir, "b.dng", DAYLIGHT), import_raw(&editor, &dir, "c.dng", [1.0, 0.25, 0.9])];
    let past_the_ends = {
        let info = editor.session.lock().unwrap().source_info(PhotoId(photos[2]));
        !(2000.0..=50000.0).contains(&info.as_shot_temp) || info.as_shot_tint.abs() > 150.0
    };
    assert!(past_the_ends);
    for photo in photos {
        let added = (pixels(&editor, photo), editor.controls(photo).unwrap());
        let ids = ["wb.temp", "wb.tint", "detail.sharpenAmount", "light.exposure"];
        for by_command in [false, true] {
            for id in ids {
                let c = control(&editor, photo, id);
                set(&editor, photo, id, c.default_value + (c.max - c.default_value) / 4.0 - (c.default_value - c.min) / 8.0);
            }
            assert_ne!(pixels(&editor, photo), added.0);
            for id in ids {
                if by_command {
                    run(&editor, photo, "develop.resetControl", json!({"control": id}));
                } else {
                    set(&editor, photo, id, control(&editor, photo, id).default_value);
                }
            }
            assert!(pixels(&editor, photo) == added.0, "photo {photo}, by command: {by_command}");
            assert_eq!(editor.controls(photo).unwrap(), added.1);
            assert!(!editor.photo(photo).unwrap().edited);
        }
    }
}

#[test]
fn a_reset_in_a_drag_belongs_to_the_drag() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    let drag = run(&editor, photo, "develop.beginInteraction", json!({"label": "Temp"}))["interaction"].clone();
    for value in [20.0, 0.0, 30.0] {
        run(&editor, photo, "develop.set", json!({"values": {"wb.temp": value}, "interaction": drag}));
        assert_eq!(control(&editor, photo, "wb.temp").value, value);
    }
    run(&editor, photo, "develop.endInteraction", json!({}));
    let steps = run(&editor, photo, "history.list", json!({}))["history"].as_array().unwrap().len();
    assert_eq!(steps, 2); // the import and the drag
    let ended = editor.execute(Some(photo), "develop.set".into(), json!({"values": {"wb.temp": 0.0}, "interaction": drag}).to_string());
    assert!(matches!(ended, Err(EditorError::InvalidRequest(_))), "{ended:?}");
}

#[test]
fn white_balance_set_with_other_sliders_leaves_none_out() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    set(&editor, photo, "wb.temp", 40.0);
    run(&editor, photo, "develop.set", json!({"values": {"wb.temp": 0.0, "wb.tint": 7.0, "light.exposure": 1.5}}));
    let value = |id| control(&editor, photo, id).value;
    assert_eq!((value("wb.temp"), value("wb.tint"), value("light.exposure")), (0.0, 7.0, 1.5));
}

#[test]
fn the_old_slider_list_says_the_same() {
    let dir = Scratch::new();
    let editor = dir.open();
    for photo in [import(&editor, &dir, "a.png", 1), import_raw(&editor, &dir, "b.dng", DAYLIGHT)] {
        let answer = run(&editor, photo, "develop.controls", json!({}));
        let controls = editor.controls(photo).unwrap();
        assert_eq!(answer.as_array().unwrap().len(), controls.len());
        for (old, new) in answer.as_array().unwrap().iter().zip(controls) {
            let numbers = ["min", "max", "default", "step", "value"].map(|key| old[key].as_f64().unwrap());
            assert_eq!(old["id"], new.id);
            assert_eq!(numbers, [new.min, new.max, new.default_value, new.step, new.value], "{}", new.id);
            assert_eq!((&old["track"]["kind"], old["track"]["band"].as_u64().unwrap_or(0)), (&json!(new.track_kind), u64::from(new.track_band)));
        }
    }
    assert_eq!(control(&editor, 1, "mixer.orange.sat").track_kind, "sat");
    assert_ne!(control(&editor, 1, "mixer.orange.sat").track_band, control(&editor, 1, "mixer.blue.sat").track_band);
}

#[test]
fn reading_another_photos_sliders_leaves_a_drag_running() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let b = import(&editor, &dir, "b.png", 2);
    set(&editor, b, "light.contrast", 12.0);
    let drag = run(&editor, a, "develop.beginInteraction", json!({"label": "Contrast"}))["interaction"].clone();
    assert_eq!(control(&editor, b, "light.contrast").value, 12.0);
    run(&editor, a, "develop.set", json!({"control": "light.contrast", "value": 5.0, "interaction": drag}));
    assert_eq!(control(&editor, a, "light.contrast").value, 5.0);
}

#[test]
fn what_is_not_a_slider_or_a_photo_is_refused() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    for (command, params) in [
        ("develop.set", json!({"control": "wb.warmth", "value": 1.0})),
        ("develop.set", json!({"values": {"wb.temp": "warm"}})),
        ("develop.set", json!({"values": {"wb.temp": 1.0, "light.exposure": null}})),
        ("develop.resetControl", json!({"control": "wb.warmth"})),
        ("develop.resetControl", json!({})),
    ] {
        let answer = editor.execute(Some(photo), command.into(), params.to_string());
        assert!(matches!(answer, Err(EditorError::InvalidRequest(_))), "{params}: {answer:?}");
    }
    assert!(matches!(editor.controls(photo + 1), Err(EditorError::InvalidRequest(_))));
}

#[test]
fn the_settings_of_the_named_photo_can_be_read() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    import(&editor, &dir, "b.png", 2);
    run(&editor, a, "develop.treatment", json!({"bw": true}));
    run(&editor, a, "develop.curve", json!({"channel": "red", "points": [[0.0, 0.0], [0.5, 0.6], [1.0, 1.0]]}));
    let settings = run(&editor, a, "develop.get", json!({}));
    assert_eq!((&settings["treatment"], &settings["curve"]["red"][1]["y"]), (&json!("bw"), &json!(0.6)));
}
