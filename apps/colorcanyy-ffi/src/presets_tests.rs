//! Presets: the list, what one looks like before it is applied, applying one with an amount, and the user's own.

use crate::delete_security_tests::import;
use crate::history_tests::{develop, exec, history, run, set};
use crate::import_tests::{dng, dng_edited, xmp};
use crate::points_tests::{DRAWN_MASK, brush_lands_where_touched, drawn_mask_has_its_handle_where_it_shows, facade};
use crate::preset_import_security_tests::import_file;
use crate::tests::Scratch;
use crate::{Editor, EditorError, PixelImage, PresetAmount, PresetInfo, PreviewRequest, RegionImage, RegionRequest};
use lightcraft_codecs::{EncodeImage, EncodeMeta, Samples, encode_png};
use lightcraft_engine::develop::{Geometry, Upright};
use serde_json::{Value, json};
use std::collections::BTreeSet;

const WARM: &str = "lc.warm-glow";
const COOL: &str = "lc.cool-morning";

fn apply(editor: &Editor, photo: u64, preset: &str, amount: u32) {
    editor.apply_preset(photo, preset.into(), amount).unwrap();
}

fn applied(editor: &Editor, photo: u64) -> Option<(String, u32)> {
    editor.applied_preset(photo).unwrap().map(|p| (p.preset_id, p.amount))
}

fn undo(editor: &Editor, photo: u64) {
    run(editor, photo, "history.previous", json!({}));
}

fn steps(editor: &Editor, photo: u64) -> usize {
    history(editor, photo).0.as_array().unwrap().len()
}

/// Saves the photo's settings as a preset.
fn create(editor: &Editor, photo: u64, params: Value) -> String {
    run(editor, photo, "preset.create", params)["id"].as_str().unwrap().into()
}

fn import_bytes(editor: &Editor, dir: &Scratch, name: &str, bytes: Vec<u8>) -> u64 {
    let path = dir.path().join(name);
    std::fs::write(&path, bytes).unwrap();
    editor.import_photo(path.to_str().unwrap().into()).unwrap().photo.id
}

/// A photo of 600 x 400 pixels with many colours.
fn import_colors(editor: &Editor, dir: &Scratch) -> u64 {
    let (width, height) = (600, 400);
    let data: Vec<u8> = (0..width * height).flat_map(|i| [(i % width * 255 / width) as u8, (i / width * 255 / height) as u8, 120]).collect();
    let png = encode_png(&EncodeImage { width, height, channels: 3, samples: Samples::U8(&data) }, &EncodeMeta::default()).unwrap();
    import_bytes(editor, dir, "colors.png", png)
}

fn preview(editor: &Editor, photo_id: u64, before: bool, preset: Option<PresetAmount>) -> Result<PixelImage, EditorError> {
    editor.render_preview(PreviewRequest { photo_id, max_width: 200, max_height: 200, draft: false, before, mask_overlay: None, preset, stamp: None })
}

fn region(editor: &Editor, photo_id: u64, before: bool, preset: Option<PresetAmount>) -> Result<RegionImage, EditorError> {
    let [left, top, right, bottom] = [0.2, 0.3, 0.7, 0.8];
    let (max_width, max_height) = (300, 300);
    editor.render_region(RegionRequest {
        photo_id,
        left,
        top,
        right,
        bottom,
        max_width,
        max_height,
        before,
        draft: false,
        mask_overlay: None,
        preset,
        stamp: None,
    })
}

/// How far two images of one size are apart, on average and in steps of brightness.
fn apart(a: &PixelImage, b: &PixelImage) -> f64 {
    assert_eq!((a.width, a.height), (b.width, b.height));
    a.rgba.iter().zip(&b.rgba).map(|(a, b)| f64::from(a.abs_diff(*b))).sum::<f64>() / a.rgba.len() as f64
}

fn some(preset: &str, amount: u32) -> Option<PresetAmount> {
    Some(PresetAmount { preset_id: preset.into(), amount })
}

#[test]
fn the_built_in_presets_come_first_and_the_users_after_them() {
    let dir = Scratch::new();
    let editor = dir.open();
    let built_in = editor.presets().unwrap();
    assert!(built_in.iter().all(|p| p.built_in && !p.favorite && !p.name.is_empty()));
    // the app translates these by name
    let groups: BTreeSet<&str> = built_in.iter().map(|p| p.group.as_str()).collect();
    let known = ["B&W", "Color", "Digital", "Film", "Food", "Landscape", "Portrait", "Seasons", "Style", "Urban", "Vintage"];
    assert_eq!(groups.into_iter().collect::<Vec<_>>(), known);

    let a = import(&editor, &dir, "a.png", 1);
    let id = create(&editor, a, json!({"name": "Mine"}));
    exec(&editor, None, "preset.favorite", json!({"id": WARM, "favorite": true})).unwrap();
    drop(editor);
    let presets = dir.open().presets().unwrap();
    assert_eq!(presets.len(), built_in.len() + 1);
    let mine = PresetInfo { id, name: "Mine".into(), group: "User Presets".into(), favorite: false, built_in: false };
    assert_eq!(presets.last(), Some(&mine));
    assert_eq!(presets.iter().filter(|p| p.favorite).map(|p| p.id.as_str()).collect::<Vec<_>>(), [WARM]);
}

/// A tap, the amount moved, another preset: one step, and undo goes back to the state before all of it.
#[test]
fn a_preset_and_every_change_of_it_are_one_step() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let untouched = develop(&editor, a);
    apply(&editor, a, WARM, 100);
    assert_ne!(develop(&editor, a), untouched);
    undo(&editor, a);
    assert_eq!(develop(&editor, a), untouched);

    set(&editor, a, "light.exposure", 0.5);
    set(&editor, a, "color.vibrance", -30.0);
    let (before, count) = (develop(&editor, a), steps(&editor, a));
    for (preset, amount) in [(WARM, 100), (WARM, 40), (WARM, 200), (WARM, 0), (COOL, 100), (WARM, 100)] {
        apply(&editor, a, preset, amount);
        assert_eq!(steps(&editor, a), count + 1, "{preset} {amount}");
    }
    let after = develop(&editor, a);
    undo(&editor, a);
    assert_eq!(develop(&editor, a), before);
    run(&editor, a, "history.next", json!({}));
    assert_eq!(develop(&editor, a), after);
}

/// Neither an amount nor an earlier preset adds up: the settings are those of a photo that only ever had the last one.
#[test]
fn a_preset_goes_on_the_settings_from_before_the_preset() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photos = [import(&editor, &dir, "a.png", 1), import(&editor, &dir, "b.png", 2)];
    for photo in photos {
        set(&editor, photo, "light.contrast", 25.0);
        set(&editor, photo, "color.vibrance", -30.0);
    }
    let [a, b] = photos;
    let before = develop(&editor, b);
    for (preset, amount) in [(WARM, 100), (WARM, 50), (WARM, 200), (COOL, 80), ("lc.bw-high-contrast", 100), (WARM, 0)] {
        apply(&editor, a, preset, amount);
        assert_eq!(develop(&editor, b), before, "the other photo changed");
        apply(&editor, b, preset, amount);
        assert_eq!(develop(&editor, a), develop(&editor, b), "{preset} {amount}");
        undo(&editor, b);
    }
}

/// Also on a raw photo, whose white balance is in kelvin, and for a preset that names only one of its two numbers.
#[test]
fn an_untouched_photo_gets_the_settings_the_engines_own_command_gives() {
    let dir = Scratch::new();
    let editor = dir.open();
    let warmer = import_warmer(&editor, &dir);
    let photos = [import(&editor, &dir, "a.png", 1), import_bytes(&editor, &dir, "b.dng", dng(64, 48, [0.5, 1.0, 0.7]))];
    for photo in photos {
        for (preset, amount) in [(WARM, 100), (WARM, 40), (warmer.as_str(), 100), (warmer.as_str(), 150)] {
            let by_engine = {
                let mut session = editor.session.lock().unwrap();
                session.execute("library.select", &json!({"ids": [photo]})).unwrap();
                session.execute("preset.apply", &json!({"id": preset, "amount": amount})).unwrap();
                session.develop_of(lightcraft_engine::catalog::PhotoId(photo)).unwrap()
            };
            undo(&editor, photo);
            assert_ne!(develop(&editor, photo), by_engine);
            apply(&editor, photo, preset, amount);
            assert_eq!(develop(&editor, photo), by_engine, "{preset} {amount}");
            undo(&editor, photo);
        }
    }
}

/// The amount makes a preset's colour stronger or weaker, never another colour.
#[test]
fn the_amount_scales_the_grading_and_leaves_its_hue() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let wheels =
        json!({"shadows": {"hue": 215.0, "sat": 20.0, "lum": -10.0}, "midtones": {"hue": 30, "sat": 8.0}, "global": {"hue": 400.0, "sat": 5.0}});
    let file = json!([{"id": "", "name": "Blue", "group": "", "settings": {"grading": wheels}}]).to_string();
    let from_file = import_file(&editor, &dir, "blue.lcpreset", file.as_bytes()).unwrap().imported[0].id.clone();
    apply(&editor, a, &from_file, 100);
    let own = create(&editor, a, json!({"name": "Mine", "groups": ["colorGrading"]}));
    undo(&editor, a);

    // the photo's own colours: one in a region the presets name, one that only the user's own names
    set(&editor, a, "grading.midtones.lum", 12.0);
    set(&editor, a, "grading.highlights.hue", 90.0);
    let before = develop(&editor, a);
    for (amount, sat, lum) in [(1, 0.2, -0.1), (50, 10.0, -5.0), (100, 20.0, -10.0), (200, 40.0, -20.0)] {
        for preset in [&from_file, &own] {
            apply(&editor, a, preset, amount);
            let g = develop(&editor, a).grading;
            assert_eq!((g.shadows.hue, g.midtones.hue, g.global.hue % 360.0), (215.0, 30.0, 0.0), "{amount}");
            assert!((g.shadows.sat - sat).abs() < 1e-9 && (g.shadows.lum - lum).abs() < 1e-9, "{amount}: {:?}", g.shadows);
            assert_eq!(applied(&editor, a), Some((preset.clone(), amount)));
            let shown = preview(&editor, a, false, None).unwrap();
            undo(&editor, a);
            assert_eq!(preview(&editor, a, false, some(preset, amount)).unwrap().rgba, shown.rgba);
        }
        apply(&editor, a, &from_file, amount);
        let g = develop(&editor, a).grading;
        assert_eq!((g.highlights, g.midtones.lum), (before.grading.highlights, 12.0), "not named");
        undo(&editor, a);
    }
    apply(&editor, a, &from_file, 0);
    assert_eq!(develop(&editor, a), before);
}

/// A preset file that grades the shadows with one colour.
fn import_shadows(editor: &Editor, dir: &Scratch, hue: f64, sat: f64) -> String {
    let file = json!([{"id": "", "name": "Shadows", "group": "", "settings": {"grading": {"shadows": {"hue": hue, "sat": sat}}}}]).to_string();
    import_file(editor, dir, "shadows.lcpreset", file.as_bytes()).unwrap().imported[0].id.clone()
}

/// Up to 100 % the photo's colour and the preset's are mixed, above it the preset's gets stronger.
#[test]
fn a_presets_colour_mixes_with_the_photos_own() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    set(&editor, a, "grading.shadows.hue", 40.0);
    set(&editor, a, "grading.shadows.sat", 30.0);
    let before = develop(&editor, a);
    let blue = import_shadows(&editor, &dir, 215.0, 20.0);
    let opposite = import_shadows(&editor, &dir, 220.0, 30.0);
    let strong = import_shadows(&editor, &dir, 215.0, 80.0);
    for (preset, amount, hue, sat) in [
        (&blue, 1, 40.03385, 29.50077),
        (&blue, 50, 49.81474, 5.11288),
        (&blue, 100, 215.0, 20.0),
        (&blue, 150, 215.0, 30.0),
        (&blue, 200, 215.0, 40.0),
        (&opposite, 50, 220.0, 0.0),
        (&strong, 200, 215.0, 100.0),
    ] {
        apply(&editor, a, preset, amount);
        let shadows = develop(&editor, a).grading.shadows;
        assert!((shadows.hue - hue).abs() < 1e-4 && (shadows.sat - sat).abs() < 1e-4, "{amount}: {shadows:?}, not {hue} and {sat}");
        assert_eq!(applied(&editor, a), Some((preset.clone(), amount)));
    }
    apply(&editor, a, &blue, 0);
    assert_eq!(develop(&editor, a), before);
}

/// A preset the user saved has hue 0 and no saturation where it has no colour: that is no red.
#[test]
fn a_region_without_colour_in_a_saved_preset_only_weakens_the_photos_colour() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let b = import(&editor, &dir, "b.png", 2);
    set(&editor, a, "grading.highlights.hue", 215.0);
    set(&editor, a, "grading.highlights.sat", 20.0);
    let own = create(&editor, a, json!({"name": "Mine", "groups": ["colorGrading"]}));
    set(&editor, b, "grading.shadows.hue", 40.0);
    set(&editor, b, "grading.shadows.sat", 30.0);
    for (amount, sat) in [(1, 29.7), (50, 15.0), (99, 0.3), (100, 0.0), (200, 0.0)] {
        apply(&editor, b, &own, amount);
        let g = develop(&editor, b).grading;
        assert!((g.shadows.sat - sat).abs() < 1e-6 && (sat == 0.0 || (g.shadows.hue - 40.0).abs() < 1e-4), "{amount}: {:?}", g.shadows);
        assert_eq!(g.highlights.hue, 215.0, "{amount}");
    }
}

/// A preset file whose white balance names only one of its two numbers: the other one is the photo's.
fn import_warmer(editor: &Editor, dir: &Scratch) -> String {
    let file = json!([{"id": "", "name": "Warmer", "group": "", "settings": {"wb": {"temp": 7600.0}}}]).to_string();
    import_file(editor, dir, "warmer.lcpreset", file.as_bytes()).unwrap().imported[0].id.clone()
}

/// Also for a preset that only switches something, where the settings do not tell the amount, and on a raw photo.
#[test]
fn the_applied_preset_and_its_amount_are_found_also_after_reopening() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    assert_eq!(applied(&editor, a), None);
    run(&editor, a, "develop.treatment", json!({"treatment": "bw"}));
    let switch = create(&editor, a, json!({"name": "Fade 70%", "groups": ["treatment"]}));
    undo(&editor, a);
    set(&editor, a, "color.vibrance", 12.0);
    for preset in editor.presets().unwrap() {
        for amount in [0, 30, 50, 100, 173, 200] {
            apply(&editor, a, &preset.id, amount);
            assert_eq!(applied(&editor, a), Some((preset.id.clone(), amount)));
        }
    }
    apply(&editor, a, &switch, 70);
    let raw = import_bytes(&editor, &dir, "b.dng", dng(64, 48, [0.5, 1.0, 0.7]));
    let warmer = import_warmer(&editor, &dir);
    apply(&editor, raw, &warmer, 130);
    drop(editor);
    let editor = dir.open();
    assert_eq!(applied(&editor, raw), Some((warmer, 130)));
    assert_eq!(applied(&editor, a), Some((switch, 70)));
    undo(&editor, a);
    assert_eq!(applied(&editor, a), None);
}

#[test]
fn after_another_edit_none_is_applied_and_the_next_preset_goes_on_top() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    apply(&editor, a, WARM, 100);
    let warm = develop(&editor, a);
    set(&editor, a, "light.exposure", 1.0);
    assert_eq!(applied(&editor, a), None);
    let (edited, count) = (develop(&editor, a), steps(&editor, a));
    apply(&editor, a, COOL, 100);
    assert_eq!((applied(&editor, a), steps(&editor, a)), (Some((COOL.into(), 100)), count + 1));
    assert_eq!(develop(&editor, a).light.exposure, 1.0);
    undo(&editor, a);
    assert_eq!(develop(&editor, a), edited);
    undo(&editor, a);
    assert_eq!((develop(&editor, a), applied(&editor, a)), (warm, Some((WARM.into(), 100))));
}

#[test]
fn a_running_drag_becomes_a_step_of_its_own_below_the_preset() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    apply(&editor, a, COOL, 100);
    run(&editor, a, "develop.beginInteraction", json!({"label": "Exposure"}));
    set(&editor, a, "light.exposure", 1.0);
    let dragged = develop(&editor, a);
    assert_eq!(applied(&editor, a), None);
    apply(&editor, a, WARM, 100);
    assert_eq!(develop(&editor, a).light.exposure, 1.0);
    undo(&editor, a);
    assert_eq!(develop(&editor, a), dragged);
    undo(&editor, a);
    assert_eq!(applied(&editor, a), Some((COOL.into(), 100)));
}

#[test]
fn applying_what_is_applied_already_keeps_the_steps_that_can_be_redone() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    apply(&editor, a, WARM, 70);
    set(&editor, a, "light.exposure", 1.0);
    undo(&editor, a);
    let before = history(&editor, a);
    apply(&editor, a, WARM, 70);
    assert_eq!(history(&editor, a), before);
}

/// Each preset is shown while the one before it is applied, so it would show if they added up.
#[test]
fn a_preset_looks_the_same_before_and_after_it_is_applied() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import_colors(&editor, &dir);
    set(&editor, a, "light.exposure", 0.3);
    run(&editor, a, "crop.set", json!({"rect": [0.1, 0.1, 0.5, 0.9]}));
    let show =
        |before, preset: Option<PresetAmount>| (preview(&editor, a, before, preset.clone()).unwrap(), region(&editor, a, before, preset).unwrap());
    let (plain, original) = (show(false, None), show(true, None));
    for (preset, amount) in [(WARM, 100), (COOL, 60), (WARM, 180), (WARM, 0)] {
        let state = (develop(&editor, a), history(&editor, a));
        let shown = show(false, some(preset, amount));
        assert!(show(true, some(preset, amount)) == original, "{preset} {amount}: the original");
        assert_eq!((develop(&editor, a), history(&editor, a)), state);
        apply(&editor, a, preset, amount);
        assert!(show(false, None) == shown, "{preset} {amount}");
        assert_eq!(shown == plain, amount == 0, "{preset} {amount}");
    }
}

/// An own preset can bring a crop: the picture gets its shape before the preset is applied too.
#[test]
fn a_preview_takes_the_shape_the_preset_gives_the_photo() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import_colors(&editor, &dir);
    run(&editor, a, "crop.set", json!({"rect": [0.3, 0.0, 0.5, 1.0]}));
    let tall = create(&editor, a, json!({"name": "Tall", "groups": ["crop"]}));
    run(&editor, a, "crop.reset", json!({}));
    let show = |preset: Option<PresetAmount>| (preview(&editor, a, false, preset.clone()).unwrap(), region(&editor, a, false, preset).unwrap());
    let shown = show(some(&tall, 100));
    assert!(shown.0.height > shown.0.width);
    apply(&editor, a, &tall, 100);
    let after = show(None);
    let edges = |r: &RegionImage| [r.left, r.top, r.right, r.bottom];
    assert_eq!(edges(&shown.1), edges(&after.1));
    assert!(apart(&shown.0, &after.0) < 2.0 && apart(&shown.1.image, &after.1.image) < 2.0);
}

/// A tight crop needs more of the photo than the whole of it at the same size does.
#[test]
fn a_preview_has_the_detail_the_presets_crop_needs() {
    let dir = Scratch::new();
    let editor = dir.open();
    let (width, height) = (1600, 1200);
    let data: Vec<u8> = (0..width * height).flat_map(|i| [if (i % width / 6 + i / width / 6) % 2 == 0 { 40 } else { 210 }; 3]).collect();
    let png = encode_png(&EncodeImage { width, height, channels: 3, samples: Samples::U8(&data) }, &EncodeMeta::default()).unwrap();
    let a = import_bytes(&editor, &dir, "checks.png", png);
    run(&editor, a, "crop.set", json!({"rect": [0.4, 0.4, 0.6, 0.6]}));
    let tight = create(&editor, a, json!({"name": "Tight", "groups": ["crop"]}));
    run(&editor, a, "crop.reset", json!({}));
    let show = |preset: Option<PresetAmount>| (preview(&editor, a, false, preset.clone()).unwrap(), region(&editor, a, false, preset).unwrap().image);
    let shown = show(some(&tight, 100));
    apply(&editor, a, &tight, 100);
    let after = show(None);
    let apart = (apart(&shown.0, &after.0), apart(&shown.1, &after.1));
    assert!(apart.0 < 2.0 && apart.1 < 2.0, "{apart:?}");
}

#[test]
fn a_thumbnail_shows_the_preset_on_the_settings_from_before_the_applied_one() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import_colors(&editor, &dir);
    set(&editor, a, "light.exposure", 0.8);
    let thumbnail = |preset: &str, edge| editor.preset_thumbnail(a, preset.into(), edge).unwrap();
    let (warm, cool) = (thumbnail(WARM, 192), thumbnail(COOL, 192));
    assert_eq!((warm.width, warm.height), (192, 128));
    assert!(warm != cool);
    apply(&editor, a, WARM, 60);
    let state = (develop(&editor, a), history(&editor, a));
    assert!(thumbnail(WARM, 192) == warm && thumbnail(COOL, 192) == cool);
    assert_eq!(thumbnail(COOL, 4000).width, 512);
    assert_eq!((develop(&editor, a), history(&editor, a)), state);
    // after another edit, on the settings as they are
    set(&editor, a, "light.exposure", -2.0);
    assert!(thumbnail(COOL, 192) != cool);
}

#[test]
fn an_unknown_photo_or_preset_or_amount_is_refused_and_changes_nothing() {
    #[track_caller]
    fn refused<T: std::fmt::Debug>(result: Result<T, EditorError>) {
        assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "{result:?}");
    }
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    apply(&editor, a, WARM, 100);
    let state = (develop(&editor, a), history(&editor, a));
    for (photo, preset, amount) in [(a + 1000, WARM, 100), (a, "no.such", 100), (a, "", 100), (a, WARM, 201), (a, WARM, u32::MAX)] {
        refused(editor.apply_preset(photo, preset.into(), amount));
        refused(preview(&editor, photo, false, some(preset, amount)));
        refused(region(&editor, photo, false, some(preset, amount)));
    }
    for (photo, preset, edge) in [(a + 1000, WARM, 192), (a, "no.such", 192), (a, WARM, 0)] {
        refused(editor.preset_thumbnail(photo, preset.into(), edge));
    }
    refused(editor.applied_preset(a + 1000));
    assert_eq!((develop(&editor, a), history(&editor, a)), state);
}

#[test]
fn a_users_preset_gets_a_trimmed_name_and_never_an_empty_one() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let id = create(&editor, a, json!({"name": "  Mine ", "group": " Trips "}));
    let last = || editor.presets().unwrap().pop().map(|p| (p.id, p.name, p.group));
    assert_eq!(last(), Some((id.clone(), "Mine".into(), "Trips".into())));
    run(&editor, a, "preset.rename", json!({"id": id, "name": " Yours\n"}));
    assert_eq!(last(), Some((id.clone(), "Yours".into(), "Trips".into())));

    let before = editor.presets().unwrap();
    for name in [json!(""), json!(" \n"), json!("x".repeat(101)), json!(7), Value::Null] {
        for (command, params) in [
            ("preset.create", json!({"name": name})),
            ("preset.create", json!({"name": "Fine", "group": name})),
            ("preset.rename", json!({"id": id, "name": name})),
        ] {
            // no group, or none that can be read, is the engine's own
            if params["group"] == json!(7) || params.get("group") == Some(&Value::Null) {
                continue;
            }
            let result = exec(&editor, Some(a), command, params.clone());
            assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "{command} {params}: {result:?}");
        }
    }
    for command in ["preset.rename", "preset.delete"] {
        let result = exec(&editor, None, command, json!({"id": WARM, "name": "Mine"}));
        assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "{command}: {result:?}");
    }
    assert_eq!(editor.presets().unwrap(), before);
}

#[test]
fn a_renamed_preset_stays_the_applied_one_and_a_deleted_one_does_not() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let before = develop(&editor, a);
    let [dark, bright] = [-1.0, 1.0].map(|exposure| {
        set(&editor, a, "light.exposure", exposure);
        create(&editor, a, json!({"name": "Mine"}))
    });
    run(&editor, a, "history.restore", json!({"index": 0}));
    for id in [&dark, &bright] {
        apply(&editor, a, id, 60);
        assert_eq!(applied(&editor, a), Some((id.clone(), 60)));
    }
    exec(&editor, None, "preset.rename", json!({"id": bright, "name": "Other"})).unwrap();
    assert_eq!(applied(&editor, a), Some((bright.clone(), 60)));

    let state = (develop(&editor, a), history(&editor, a));
    exec(&editor, None, "preset.delete", json!({"id": bright})).unwrap();
    assert_eq!((develop(&editor, a), history(&editor, a)), state);
    assert_eq!(applied(&editor, a), None);
    // the next one still takes its place
    apply(&editor, a, &dark, 100);
    assert_eq!(steps(&editor, a), state.1.0.as_array().unwrap().len());
    undo(&editor, a);
    assert_eq!(develop(&editor, a), before);
}

fn geometry(editor: &Editor, photo: u64) -> Geometry {
    develop(editor, photo).geometry.clone()
}

/// A preset file names the correction without holding it, and one saved from a photo holds that photo's: either way it
/// is worked out on the photo at hand.
#[test]
fn an_automatic_perspective_is_never_taken_from_another_photo_or_another_kind() {
    let dir = Scratch::new();
    let editor = dir.open();
    let [auto, vertical] = [("auto.xmp", 1), ("vertical.xmp", 3)].map(|(name, kind)| {
        let file = xmp(&format!(r#"crs:PerspectiveUpright="{kind}""#), "");
        import_file(&editor, &dir, name, file.as_bytes()).unwrap().imported[0].id.clone()
    });
    let photo = |name: &str, upside_down: bool| {
        let light = |x, y| facade(x, if upside_down { 479 - y } else { y });
        import_bytes(&editor, &dir, name, dng_edited(640, 480, 0.0, "", "", light))
    };
    let (a, b) = (photo("a.dng", false), photo("b.dng", true));

    apply(&editor, a, &auto, 100);
    assert_eq!((steps(&editor, a), applied(&editor, a)), (2, Some((auto.clone(), 100))));
    let of_a = geometry(&editor, a);
    assert!(of_a.upright == Upright::Auto && of_a.upright_transform.is_some());
    let saved = create(&editor, a, json!({"name": "Mine", "groups": ["geometry"]}));

    let untouched = geometry(&editor, b);
    let show = |preset| preview(&editor, b, false, preset).unwrap();
    let (plain, shown) = (show(None), show(some(&auto, 100)));
    apply(&editor, b, &auto, 100);
    let of_b = geometry(&editor, b);
    assert!(of_b.upright_transform.is_some() && of_b.upright_transform != of_a.upright_transform);
    // it is worked out again for each size it is shown at
    assert!(apart(&show(None), &shown) < apart(&shown, &plain) / 4.0);
    apply(&editor, b, &saved, 100);
    assert_eq!((geometry(&editor, b), applied(&editor, b)), (of_b, Some((saved, 100))));

    apply(&editor, b, &vertical, 100);
    let of_kind = geometry(&editor, b);
    apply(&editor, b, &auto, 100);
    set(&editor, b, "light.exposure", 0.5);
    apply(&editor, b, &vertical, 100);
    assert_eq!(geometry(&editor, b), of_kind);
    // below half the preset leaves a choice to the photo
    undo(&editor, b);
    undo(&editor, b);
    apply(&editor, b, &vertical, 30);
    assert_eq!(geometry(&editor, b), untouched);
}

/// Another program's preset names a perspective without holding it, and has its masks on the photo after the lens
/// correction: applied, both are what the points of the shown photo go by.
#[test]
fn points_fit_the_picture_another_programs_preset_makes() {
    let dir = Scratch::new();
    let editor = dir.open();
    let file = xmp(r#"crs:PerspectiveUpright="1""#, DRAWN_MASK);
    let preset = import_file(&editor, &dir, "a.xmp", file.as_bytes()).unwrap().imported.remove(0).id;
    let photo = import_bytes(&editor, &dir, "a.dng", dng_edited(640, 480, -0.12, r#"crs:LensProfileEnable="1""#, "", facade));
    apply(&editor, photo, &preset, 100);
    assert!(geometry(&editor, photo).upright_transform.is_some());
    drawn_mask_has_its_handle_where_it_shows(&editor, photo);
    exec(&editor, Some(photo), "mask.delete", json!({"id": develop(&editor, photo).masks[0].id})).unwrap();
    brush_lands_where_touched(&editor, photo);
}
