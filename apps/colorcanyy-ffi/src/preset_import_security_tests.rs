//! Preset files are untrusted: what the list takes of a good one, and that a damaged or hostile one harms nothing.

use crate::delete_security_tests::import;
use crate::history_tests::{develop, exec, history, run};
use crate::import_security_tests::source;
use crate::import_tests::xmp;
use crate::tests::Scratch;
use crate::{Editor, EditorError, PresetAmount, PresetImportResult, PresetInfo, PreviewRequest, RegionRequest};
use lightcraft_engine::develop::DevelopSettings;
use serde_json::{Value, json};

pub(crate) fn import_file(editor: &Editor, dir: &Scratch, name: &str, bytes: &[u8]) -> Result<PresetImportResult, EditorError> {
    editor.import_presets(source(dir, name, bytes).to_str().unwrap().into())
}

/// A preset file of the engine's own kind.
fn lcpreset(presets: Value) -> Vec<u8> {
    json!({"format": "lightcraft.preset", "version": 1, "presets": presets}).to_string().into_bytes()
}

fn preset(name: &str, settings: Value) -> Value {
    json!({"id": "", "name": name, "group": "", "settings": settings})
}

fn settings(settings: Value) -> Vec<u8> {
    lcpreset(json!([preset("One", settings)]))
}

fn names(presets: &[PresetInfo]) -> Vec<(&str, &str)> {
    presets.iter().map(|p| (p.name.as_str(), p.group.as_str())).collect()
}

/// The file cannot pass a preset off as one of the app's.
#[test]
fn a_file_brings_the_presets_the_list_does_not_have_yet() {
    let dir = Scratch::new();
    let editor = dir.open();
    let before = editor.presets().unwrap();
    let file = lcpreset(json!([
        {"id": "lc.warm-glow", "name": " Dusk ", "group": "Trips", "settings": {"light": {"exposure": -0.5}}, "builtin": true, "favorite": true},
        preset("", json!({"light": {"exposure": 0.5}})),
    ]));
    let first = import_file(&editor, &dir, "My looks.lcpreset", &file).unwrap();
    assert_eq!(names(&first.imported), [("Dusk", "Trips"), ("My looks", "Imported Presets")]);
    assert!(first.imported.iter().all(|p| !p.built_in && !p.favorite));
    assert_eq!((first.already_there, first.incomplete.len()), (0, 0));

    let again = import_file(&editor, &dir, "My looks.lcpreset", &file).unwrap();
    assert_eq!(again, PresetImportResult { imported: vec![], already_there: 2, incomplete: vec![] });
    drop(editor);
    let after = dir.open().presets().unwrap();
    assert_eq!(after, [before, first.imported].concat());
    let ids: std::collections::BTreeSet<&str> = after.iter().map(|p| p.id.as_str()).collect();
    assert_eq!(ids.len(), after.len());
}

#[test]
fn an_xmp_preset_is_named_by_itself_or_else_after_its_file() {
    let dir = Scratch::new();
    let editor = dir.open();
    let text = |tag: &str, text: &str| format!(r#"<crs:{tag}><rdf:Alt><rdf:li xml:lang="x-default">{text}</rdf:li></rdf:Alt></crs:{tag}>"#);
    let own = xmp(r#"crs:Exposure2012="+0.50""#, &(text("Name", "Dusk") + &text("Group", "Trips")));
    let none = xmp(r#"crs:Exposure2012="-0.50""#, "");
    let imported: Vec<PresetInfo> = [("a.xmp", own), ("Night walk.XMP", none)]
        .into_iter()
        .flat_map(|(name, file)| import_file(&editor, &dir, name, file.as_bytes()).unwrap().imported)
        .collect();
    assert_eq!(names(&imported), [("Dusk", "Trips"), ("Night walk", "Imported Presets")]);
    let a = import(&editor, &dir, "a.png", 1);
    editor.apply_preset(a, imported[0].id.clone(), 100).unwrap();
    assert_eq!(develop(&editor, a).light.exposure, 0.5);
}

/// The rest of such a preset still works, so it is taken, and the app can say that it is not all of it.
#[test]
fn a_preset_that_wants_more_than_the_app_can_do_is_reported() {
    let dir = Scratch::new();
    let editor = dir.open();
    let exposure = r#"crs:Exposure2012="+0.50""#;
    let mask = |shape: Value| settings(json!({"masks": [{"components": [{"shape": shape}], "adjust": {"exposure": 1.0}}]}));
    let files = [
        ("whole.xmp", xmp(exposure, "").into_bytes(), false),
        ("unknown.xmp", xmp(&format!(r#"{exposure} crs:MoireFilter="On""#), "").into_bytes(), true),
        // the photo would have to be measured
        ("auto.xmp", xmp(&format!(r#"{exposure} crs:WhiteBalance="Auto""#), "").into_bytes(), true),
        ("damaged mask.lcpreset", settings(json!({"light": {"exposure": 0.7}, "masks": [{"components": "none"}]})), true),
        // these need a model, or a profile of the user's own
        ("sky.lcpreset", mask(json!({"kind": "sky"})), false),
        ("object.lcpreset", mask(json!({"kind": "object", "hint": [{"x": 0.5, "y": 0.5}]})), true),
        ("prompt.lcpreset", mask(json!({"kind": "prompt", "text": "car"})), true),
        ("depth.lcpreset", mask(json!({"kind": "depthRange", "lo": 0.2, "hi": 0.8, "feather": 0.1})), true),
        ("denoise.lcpreset", settings(json!({"enhance": {"denoise": 50.0}})), true),
        ("fringes.lcpreset", settings(json!({"optics": {"ai_defringe": 50.0}})), true),
        ("vivid.lcpreset", settings(json!({"profile": {"id": "lc.vivid"}})), false),
        ("own profile.lcpreset", settings(json!({"profile": {"id": "lut:mine"}})), true),
    ];
    for (name, file, incomplete) in files {
        let result = import_file(&editor, &dir, name, &file).unwrap();
        let ids: Vec<&String> = result.imported.iter().map(|p| &p.id).filter(|_| incomplete).collect();
        assert_eq!(result.imported.len(), 1, "{name}");
        assert_eq!(result.incomplete.iter().collect::<Vec<_>>(), ids, "{name}");
    }
}

#[test]
fn a_file_that_holds_no_preset_is_refused_with_the_reason() {
    let dir = Scratch::new();
    let editor = dir.open();
    let before = editor.presets().unwrap();
    let good = settings(json!({"light": {"exposure": 0.5}}));
    let good_xmp = xmp(r#"crs:Exposure2012="+0.50""#, "").into_bytes();
    let brush = xmp(r#"crs:PresetType="Local" crs:LocalExposure2012="0.5""#, "").into_bytes();
    let cut = |file: &[u8]| file[..file.len() / 2].to_vec();
    let one_bad = json!([preset("Good", json!({"light": {"exposure": 0.5}})), preset("Bad", json!({"light": 5}))]);
    let corrupt: Vec<(&str, Vec<u8>)> = vec![
        ("a.lcpreset", vec![]),
        ("a.lcpreset", b"\xff\xfe\x00".to_vec()),
        ("a.lcpreset", cut(&good)),
        ("a.lcpreset", b"{}".to_vec()),
        ("a.lcpreset", b"[]".to_vec()),
        ("a.lcpreset", b"7".to_vec()),
        ("a.lcpreset", good_xmp.clone()),
        ("a.lcpreset", br#"{"format": "other", "version": 1, "presets": []}"#.to_vec()),
        ("a.lcpreset", settings(json!(7))),
        ("a.lcpreset", settings(json!({"light": 5}))),
        ("a.lcpreset", settings(json!({"light": {"exposure": "bright"}}))),
        ("a.lcpreset", lcpreset(one_bad)),
        ("a.xmp", vec![]),
        ("a.xmp", good.clone()),
        ("a.xmp", cut(&good_xmp)),
        ("a.xmp", b"\xff\xd8\xff\xe0 not text".to_vec()),
    ];
    for (name, file) in corrupt {
        let result = import_file(&editor, &dir, name, &file);
        assert!(matches!(result, Err(EditorError::Corrupt(_))), "{name} {:?}: {result:?}", String::from_utf8_lossy(&file));
    }
    for (name, file) in [
        ("a.zip", good.clone()),
        ("a.lrtemplate", good.clone()),
        ("a.dng", good_xmp),
        ("a.json", good.clone()),
        ("a", good.clone()),
        ("brush.xmp", brush),
    ] {
        let result = import_file(&editor, &dir, name, &file);
        assert!(matches!(result, Err(EditorError::Unsupported(_))), "{name}: {result:?}");
    }
    let folder = dir.path().join("folder.lcpreset");
    std::fs::create_dir(&folder).unwrap();
    let result = editor.import_presets(folder.to_str().unwrap().into());
    assert!(matches!(result, Err(EditorError::Unsupported(_))), "{result:?}");

    let mut huge = good;
    huge.resize(32 << 20, b' ');
    let result = import_file(&editor, &dir, "a.lcpreset", &huge);
    assert!(matches!(result, Err(EditorError::TooLarge(_))), "{result:?}");

    for path in ["", "a.lcpreset", "/no/such.lcpreset", "C:\\no\\such.xmp", "/"] {
        let result = editor.import_presets(path.into());
        assert!(matches!(result, Err(EditorError::InvalidRequest(_) | EditorError::Unsupported(_))), "{path}: {result:?}");
    }
    assert_eq!(editor.presets().unwrap(), before);
}

/// The engine draws nothing for a spot without points, but the app looks for the first one.
#[test]
fn a_spot_without_points_is_left_out() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let b = import(&editor, &dir, "b.png", 2);
    run(&editor, a, "spot.add", json!({"points": [[0.2, 0.3]], "source": [0.1, 0.1]}));
    let points = |photo: u64| develop(&editor, photo).spots.iter().map(|s| s.points.clone()).collect::<Vec<_>>();
    let own = points(a);
    let apply = |photo: u64, spots: Value| {
        let file = settings(json!({"light": {"exposure": 0.5}, "spots": spots}));
        let result = import_file(&editor, &dir, "a.lcpreset", &file).unwrap();
        assert!(result.incomplete.is_empty(), "{result:?}");
        editor.apply_preset(photo, result.imported[0].id.clone(), 100).unwrap();
        assert_eq!(develop(&editor, photo).light.exposure, 0.5);
        points(photo)
    };
    assert_eq!(apply(a, json!([{}, {"points": []}, []])), own, "an empty list would take the photo's own spots away");

    let kept = apply(b, json!([{"points": []}, {"points": [{"x": 0.5, "y": 0.6}]}, {}]));
    assert_eq!(kept.iter().map(|points| (points.len(), points[0].x, points[0].y)).collect::<Vec<_>>(), [(1, 0.5, 0.6)]);
}

/// Each part is drawn on its own: a small file could hold so many that showing the preset would take hours.
#[test]
fn a_file_with_more_than_a_phone_can_show_is_refused() {
    let dir = Scratch::new();
    let editor = dir.open();
    let before = editor.presets().unwrap();
    let (point, sky) = (json!({"x": 0.5, "y": 0.5}), json!({"shape": {"kind": "sky"}}));
    let many = |part: &Value| vec![part.clone(); 5000];
    let painted = |strokes: Vec<Value>| json!({"shape": {"kind": "brush", "strokes": strokes}});
    // masks that are the same in all are put on a photo once
    let masks = |count: usize| (0..count).map(|i| json!({"name": i.to_string(), "components": [sky]})).collect::<Vec<_>>();
    for (what, file) in [
        ("presets", lcpreset((0..5000).map(|i| preset(&i.to_string(), json!({"light": {"exposure": 0.5}}))).collect())),
        ("spots", settings(json!({"spots": many(&json!({"points": [point]}))}))),
        ("masks", settings(json!({"masks": masks(5000)}))),
        ("parts of a mask", settings(json!({"masks": [{"components": many(&sky)}]}))),
        ("a long painted line", settings(json!({"masks": [{"components": [painted(vec![json!({"points": vec![point.clone(); 50_000]})])]}]}))),
    ] {
        let result = import_file(&editor, &dir, "a.lcpreset", &file);
        assert!(matches!(result, Err(EditorError::TooLarge(_))), "{what}: {:?}", result.map(|r| r.imported.len()));
    }
    assert_eq!(editor.presets().unwrap(), before);

    // what a person can make in a few minutes is not too much
    let strokes = vec![json!({"points": vec![point; 100]}); 30];
    let masks = [masks(30), vec![json!({"components": [painted(strokes)]})]].concat();
    import_file(&editor, &dir, "a.lcpreset", &settings(json!({"masks": masks}))).unwrap();
}

/// Every number in `value` becomes `to`.
fn set_numbers(value: &mut Value, to: f64) {
    match value {
        Value::Number(_) => *value = json!(to),
        Value::Array(items) => items.iter_mut().for_each(|v| set_numbers(v, to)),
        Value::Object(fields) => fields.values_mut().for_each(|v| set_numbers(v, to)),
        _ => {}
    }
}

/// Numbers no slider gives, in every group of settings: refused, or the preset can be shown and applied.
#[test]
fn settings_far_out_of_bounds_harm_nothing() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let point = json!({"x": 0.4, "y": 0.6});
    let stroke = json!({"points": [point, point], "size": 0.1, "feather": 50.0, "pressure": [0.5]});
    let mask =
        |shape: Value| json!({"masks": [{"components": [{"shape": shape}], "adjust": {"exposure": 1.0, "hue": 5.0, "clarity": 5.0}, "refine": 5.0}]});
    let mut groups: Vec<Value> = match serde_json::to_value(DevelopSettings::default()).unwrap() {
        Value::Object(all) => all.into_iter().map(|(name, group)| json!({name: group})).collect(),
        other => panic!("{other}"),
    };
    groups.extend([
        mask(json!({"kind": "brush", "strokes": [stroke]})),
        mask(json!({"kind": "linear", "start": point, "end": point})),
        mask(json!({"kind": "radial", "center": point, "rx": 0.2, "ry": 0.3, "angle": 20.0, "feather": 50.0, "invert": false})),
        mask(json!({"kind": "colorRange", "samples": [[0.5, 0.1, 0.1]], "refine": 50.0})),
        mask(json!({"kind": "luminanceRange", "lo": 0.2, "hi": 0.8, "lo_feather": 0.1, "hi_feather": 0.1})),
        json!({"spots": [{"mode": "heal", "points": [point, point], "size": 0.05, "source_offset": point}]}),
        json!({"red_eye": [{"center": point, "rx": 0.1, "ry": 0.1, "pupil_size": 50.0, "darken": 50.0, "pet": true, "catchlight": point}]}),
        json!({"curve": {"master": [point, point], "red": [point]}}),
        json!({"geometry": {"upright": "guided", "guides": [[point, point], [point, point]], "constrain_crop": true}}),
        json!({"geometry": {"upright": "auto", "vertical": 1.0, "constrain_crop": true}}),
        json!({"lens_blur": {"enabled": true, "amount": 1.0, "boost": 1.0, "blur_strokes": [stroke], "area": {"center": point, "rx": 0.2, "ry": 0.2}}}),
    ]);
    let mut taken = 0;
    for group in &groups {
        for to in [1e308, -1e308, 1e9, 0.0] {
            let mut group = group.clone();
            set_numbers(&mut group, to);
            let id = match import_file(&editor, &dir, "a.lcpreset", &settings(group.clone())) {
                Ok(result) => match result.imported.first() {
                    Some(preset) => preset.id.clone(),
                    None => continue,
                },
                Err(EditorError::Corrupt(_)) => continue,
                Err(e) => panic!("{group}: {e:?}"),
            };
            let preset = Some(PresetAmount { preset_id: id.clone(), amount: 100 });
            let view =
                PreviewRequest { photo_id: a, max_width: 64, max_height: 64, draft: false, before: false, mask_overlay: None, preset, stamp: None };
            let [left, top, right, bottom] = [0.2, 0.3, 0.7, 0.8];
            let (max_width, max_height, preset) = (64, 64, view.preset.clone());
            let zoomed = RegionRequest {
                photo_id: a,
                left,
                top,
                right,
                bottom,
                max_width,
                max_height,
                before: false,
                draft: false,
                mask_overlay: None,
                preset,
                stamp: None,
            };
            let done = editor
                .preset_thumbnail(a, id.clone(), 64)
                .and_then(|_| editor.render_preview(view.clone()))
                .and_then(|_| editor.render_region(zoomed))
                .and_then(|_| editor.apply_preset(a, id, 100))
                .and_then(|()| editor.render_preview(PreviewRequest { preset: None, ..view }));
            assert!(done.is_ok(), "{group}: {done:?}");
            let photo = editor.photo(a).unwrap();
            assert!(photo.output_width > 0 && photo.output_height > 0, "{group}");
            taken += 1;
        }
    }
    assert!(taken > groups.len(), "most were refused: this checks less than it says");
    let settings = develop(&editor, a);
    drop(editor);
    assert_eq!(develop(&dir.open(), a), settings);
}

/// A number too large for its field is written as nothing, which cannot be read back: the library would not open again.
#[test]
fn no_preset_keeps_the_library_from_opening_again() {
    let dir = Scratch::new();
    let mut editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let point = |x: f64, y: f64| json!({"x": x, "y": y});
    let stroke = json!({"points": [point(0.5, 0.5)], "pressure": [1e39]});
    // a mask is moved with the perspective when it is applied, which can make a number too large only then
    let mask = |shape: Value| json!({"masks": [{"components": [{"shape": shape}], "adjust": {"exposure": 1.0}}], "geometry": {"vertical": 60.0}});
    let (mut taken, mut refused, mut refused_late) = (0, 0, 0);
    for file in [
        mask(json!({"kind": "brush", "strokes": [stroke]})),
        json!({"lens_blur": {"enabled": true, "blur_strokes": [stroke]}}),
        mask(json!({"kind": "linear", "start": point(1.7e308, 0.2), "end": point(-1.7e308, 0.7)})),
        mask(json!({"kind": "linear", "start": point(0.2, 1.7e308), "end": point(0.4, 0.7)})),
        mask(json!({"kind": "radial", "center": point(1.7e308, 0.4), "rx": 0.2, "ry": 0.1, "angle": 3.0, "feather": 50.0, "invert": false})),
        mask(json!({"kind": "brush", "strokes": [{"points": [point(1.7e308, 1.7e308)], "size": 0.1}]})),
        mask(json!({"kind": "linear", "start": point(0.2, 0.2), "end": point(0.4, 0.7)})),
    ] {
        let before = (develop(&editor, a), history(&editor, a));
        let result = match import_file(&editor, &dir, "a.lcpreset", &settings(file.clone())) {
            Ok(result) => editor.apply_preset(a, result.imported[0].id.clone(), 100).inspect_err(|_| refused_late += 1),
            Err(e) => Err(e).inspect_err(|_| refused += 1),
        };
        match result {
            Ok(()) => taken += 1,
            Err(EditorError::Corrupt(_)) => assert_eq!((develop(&editor, a), history(&editor, a)), before, "{file}"),
            Err(e) => panic!("{file}: {e:?}"),
        }
        let left = develop(&editor, a);
        drop(editor);
        editor = dir.open();
        assert_eq!(develop(&editor, a), left, "{file}");
    }
    assert!(taken > 0 && refused > 0 && refused_late > 0, "{taken} {refused} {refused_late}");
}

/// The list is one file. Nested deeper than its reader goes, a single preset would take all others with it.
#[test]
fn a_deeply_nested_preset_does_not_cost_the_user_the_others() {
    let dir = Scratch::new();
    let editor = dir.open();
    let mine = import_file(&editor, &dir, "mine.lcpreset", &settings(json!({"light": {"exposure": 0.5}}))).unwrap().imported;
    for depth in [40, 100, 118, 119, 120, 121, 122, 123, 124, 125, 126, 5000] {
        let nested = format!(r#"{{"id": "", "name": "Deep", "group": "", "settings": {{"x": {}{}}}}}"#, "[".repeat(depth), "]".repeat(depth));
        let result = import_file(&editor, &dir, "deep.lcpreset", nested.as_bytes());
        assert!(matches!(result, Err(EditorError::Corrupt(_))), "{depth}: {result:?}");
    }
    drop(editor);
    assert_eq!(dir.open().presets().unwrap().last(), mine.last());
}

#[test]
fn long_names_are_cut_to_what_a_preset_can_be_named() {
    let dir = Scratch::new();
    let editor = dir.open();
    let long = "ş".repeat(5000);
    let file = lcpreset(json!([{"id": long, "name": long, "group": long, "settings": {"light": {"exposure": 0.5}}}]));
    let preset = import_file(&editor, &dir, "a.lcpreset", &file).unwrap().imported.remove(0);
    exec(&editor, None, "preset.rename", json!({"id": preset.id, "name": preset.name})).unwrap();
    assert!(preset.name.chars().count() == 100 && preset.group.chars().count() == 100);
}

/// Every way to cut a file short, and one wrong byte anywhere: refused, or taken and usable.
#[test]
fn no_damage_to_a_file_gets_past_the_import() {
    let dir = Scratch::new();
    let editor = dir.open();
    let a = import(&editor, &dir, "a.png", 1);
    let whole = [
        ("a.lcpreset", settings(json!({"light": {"exposure": 0.5}, "crop": {"geometry": {"angle": 3.0}}}))),
        ("a.xmp", xmp(r#"crs:Exposure2012="+0.50" crs:PerspectiveUpright="1""#, "").into_bytes()),
    ];
    let mut taken = 0;
    for (name, whole) in whole {
        let cut = (0..whole.len()).step_by(3).map(|n| whole[..n].to_vec());
        let wrong = (0..whole.len()).step_by(3).map(|n| {
            let mut file = whole.clone();
            file[n] ^= 1 << (n % 7);
            file
        });
        for file in cut.chain(wrong) {
            let presets = match import_file(&editor, &dir, name, &file) {
                Ok(result) => result.imported,
                Err(EditorError::Corrupt(_) | EditorError::Unsupported(_)) => continue,
                Err(e) => panic!("{e:?}: {}", String::from_utf8_lossy(&file)),
            };
            for preset in presets {
                editor.apply_preset(a, preset.id, 100).unwrap();
                assert!(editor.applied_preset(a).unwrap().is_some());
                editor
                    .render_preview(PreviewRequest {
                        photo_id: a,
                        max_width: 8,
                        max_height: 8,
                        draft: true,
                        before: false,
                        mask_overlay: None,
                        preset: None,
                        stamp: None,
                    })
                    .unwrap();
                taken += 1;
            }
        }
    }
    assert!(taken > 0, "no damaged file was taken: this checks less than it says");
    let presets = editor.presets().unwrap();
    drop(editor);
    assert_eq!(dir.open().presets().unwrap(), presets);
}
