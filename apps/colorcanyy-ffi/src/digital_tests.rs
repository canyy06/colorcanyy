//! The app's own presets, and what becomes of an earlier preset's flash.

use crate::Editor;
use crate::delete_security_tests::import;
use crate::history_tests::{develop, exec, run, set};
use crate::tests::Scratch;
use lightcraft_engine::develop::{DevelopSettings, Mask};
use serde_json::{Value, json};

const PARTY: &str = "cc.digital.party-flash";
const NIGHT: &str = "cc.digital.night-flash";
const POCKET: &str = "cc.digital.pocket";

fn apply(editor: &Editor, photo: u64, preset: &str, amount: u32) {
    editor.apply_preset(photo, preset.into(), amount).unwrap();
}

fn flashes(editor: &Editor, photo: u64) -> Vec<Mask> {
    develop(editor, photo).masks.iter().filter(|m| m.name == "Flash").cloned().collect()
}

/// The strengths of the photo's flashes.
fn strengths(editor: &Editor, photo: u64) -> Vec<(f64, f64)> {
    flashes(editor, photo).iter().map(|m| (m.adjust.exposure, m.adjust.amount)).collect()
}

/// The names of the values in `settings` that the engine's settings do not have: it would leave them out in silence.
fn unknown(settings: &Value, known: &Value, path: &str) -> Vec<String> {
    let Value::Object(fields) = settings else { return Vec::new() };
    let fields = fields.iter().filter(|(name, _)| *name != "masks");
    fields
        .flat_map(|(name, value)| known.get(name).map_or_else(|| vec![format!("{path}{name}")], |k| unknown(value, k, &format!("{path}{name}."))))
        .collect()
}

#[test]
fn the_digital_presets_come_after_the_engines_own() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    run(&editor, a, "preset.create", json!({"name": "Mine"}));
    exec(&editor, None, "preset.favorite", json!({"id": PARTY, "favorite": true})).unwrap();
    drop(editor);
    let editor = dir.open();
    let presets = editor.presets().unwrap();
    let ours: Vec<_> = presets.iter().map(|p| (p.id.as_str(), p.name.as_str(), p.built_in, p.favorite)).collect();
    // the user's library keeps these ids, and the app translates the names
    let digital = [
        (PARTY, "Party Flash", true, true),
        (NIGHT, "Night Flash", true, false),
        (POCKET, "Pocket Digital", true, false),
        ("cc.digital.cold-sensor", "Cold Sensor", true, false),
        ("cc.digital.low-light", "Low Light", true, false),
    ];
    assert_eq!(ours[ours.len() - 6..ours.len() - 1], digital);
    assert_eq!(presets.last().unwrap().name, "Mine");
    assert_eq!(presets.iter().filter(|p| p.group == "Digital").count(), digital.len());
    for (command, params) in [("preset.rename", json!({"id": PARTY, "name": "Other"})), ("preset.delete", json!({"id": PARTY}))] {
        assert!(exec(&editor, None, command, params).is_err(), "{command}");
    }
}

#[test]
fn everything_a_digital_preset_sets_reaches_the_photo() {
    let known = serde_json::to_value(DevelopSettings::default()).unwrap();
    let known_mask = serde_json::to_value(Mask::default()).unwrap();
    for preset in crate::digital::presets() {
        assert_eq!(unknown(&preset.settings, &known, ""), Vec::<String>::new(), "{}", preset.id);
        for mask in preset.settings["masks"].as_array().into_iter().flatten() {
            assert_eq!(unknown(mask, &known_mask, ""), Vec::<String>::new(), "{}", preset.id);
        }
        let plain = DevelopSettings::default();
        let (applied, fell_back) = preset.apply_on_reporting(&plain, &plain, 1.0);
        assert!(!fell_back.merge_failed && fell_back.masks_skipped == 0, "{}", preset.id);
        assert_eq!(applied.masks.len(), preset.settings["masks"].as_array().map_or(0, Vec::len), "{}", preset.id);
        // white balance would replace what the user set, and mean something else on a raw photo; the hue of colour
        // grading would turn with the amount
        assert!(preset.settings.get("wb").is_none() && preset.settings.get("grading").is_none(), "{}", preset.id);
    }
}

#[test]
fn the_amount_scales_the_flash() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    apply(&editor, a, PARTY, 100);
    let [(exposure, 100.0)] = strengths(&editor, a)[..] else { panic!("{:?}", strengths(&editor, a)) };
    for (amount, flash) in [(50, vec![(exposure, 50.0)]), (200, vec![(exposure, 200.0)]), (0, vec![])] {
        apply(&editor, a, PARTY, amount);
        assert_eq!(strengths(&editor, a), flash, "{amount} %");
    }
}

/// The next preset goes on the settings as they are then, so without this rule its flash would keep the old strength
/// or lie on top of the old one.
#[test]
fn the_next_preset_takes_an_earlier_flash_away_also_after_another_edit() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    // turned, the photo has the circle where it was
    let edits: [&dyn Fn(); 2] = [&|| set(&editor, a, "light.exposure", 0.3), &|| {
        exec(&editor, None, "photo.rotateRight", json!({"ids": [a]})).unwrap();
    }];
    for edit in edits {
        for (next, amount, left) in [(PARTY, 50, 1), (NIGHT, 100, 1), (POCKET, 100, 0), ("lc.warm-glow", 100, 0), (POCKET, 0, 1)] {
            apply(&editor, a, PARTY, 100);
            let party = strengths(&editor, a);
            edit();
            apply(&editor, a, next, amount);
            let now = strengths(&editor, a);
            assert_eq!(now.len(), left, "{next} {amount}");
            assert_eq!(now == party, amount == 0, "{next} {amount}");
            assert_eq!(editor.applied_preset(a).unwrap().map(|p| (p.preset_id, p.amount)), Some((next.into(), amount)));
            run(&editor, a, "history.previous", json!({}));
            assert_eq!(strengths(&editor, a), party);
        }
    }
}

#[test]
fn a_flash_the_user_moved_and_the_users_own_masks_stay() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    run(&editor, a, "mask.add", json!({"kind": "radial", "name": "Flash"}));
    apply(&editor, a, PARTY, 100);
    let [own, flash] = &flashes(&editor, a)[..] else { panic!("the user's mask and the flash") };
    let mut shape = serde_json::to_value(&flash.components[0].shape).unwrap();
    shape["center"] = json!({"x": 0.4, "y": 0.5});
    run(&editor, a, "mask.update", json!({"id": flash.id, "shape": shape}));
    let kept = flashes(&editor, a);
    assert_eq!((kept.len(), &kept[0]), (2, own));
    apply(&editor, a, POCKET, 100);
    assert_eq!(flashes(&editor, a), kept);
}
