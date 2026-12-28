//! Repairs are checked by what is left of a mark: with a source that lies on the mark, or beside the photo, it stays.

use crate::tests::Scratch;
use crate::{Editor, PreviewRequest};
use lightcraft_codecs::{EncodeImage, EncodeMeta, Samples, encode_png};
use lightcraft_engine::catalog::PhotoId;
use serde_json::{Value, json};
use std::sync::Arc;

const W: usize = 300;
const H: usize = 200;
const SIZE: f64 = 0.03;

type Stroke = Vec<[f64; 2]>;

fn line(from: [f64; 2], to: [f64; 2]) -> Stroke {
    (0..=20).map(|i| f64::from(i) / 20.0).map(|t| [from[0] + (to[0] - from[0]) * t, from[1] + (to[1] - from[1]) * t]).collect()
}

fn run(editor: &Editor, photo: u64, command: &str, params: Value) -> Value {
    serde_json::from_str(&editor.execute(Some(photo), command.into(), params.to_string()).unwrap()).unwrap()
}

/// A green photo with a red mark under `stroke`.
fn marked(dir: &Scratch, stroke: &[[f64; 2]]) -> (Arc<Editor>, u64) {
    let is_marked = |x: usize, y: usize| stroke.iter().any(|p| (p[0] * W as f64 - x as f64).hypot(p[1] * H as f64 - y as f64) < 6.0);
    let pixels: Vec<u8> = (0..W * H).flat_map(|i| if is_marked(i % W, i / W) { [220, 30, 30] } else { [60, 120, 60] }).collect();
    let image = EncodeImage { width: W as u32, height: H as u32, channels: 3, samples: Samples::U8(&pixels) };
    let path = dir.path().join("marked.png");
    std::fs::write(&path, encode_png(&image, &EncodeMeta::default()).unwrap()).unwrap();
    let editor = dir.open();
    let photo = editor.import_photo(path.to_str().unwrap().into()).unwrap().photo.id;
    (editor, photo)
}

/// How many pixels are still red.
fn red(editor: &Editor, photo_id: u64) -> usize {
    let size = W as u32;
    let request =
        PreviewRequest { photo_id, max_width: size, max_height: size, draft: false, before: false, mask_overlay: None, preset: None, stamp: None };
    editor.render_preview(request).unwrap().rgba.chunks(4).filter(|p| p[0] > p[1]).count()
}

fn spot(editor: &Editor, photo: u64) -> Value {
    run(editor, photo, "develop.get", json!({}))["spots"][0].clone()
}

#[test]
fn a_mark_is_not_repaired_with_itself_or_from_beside_the_photo() {
    let scribble = (0..60).map(f64::from).map(|i| [0.4 + 0.1 * (i * 0.8).sin(), 0.3 + i * 0.004]).collect();
    let marks = [
        ("a scratch", line([0.3, 0.4], [0.6, 0.45])),
        ("a wide scribble", scribble),
        ("in from the left", line([0.0, 0.4], [0.3, 0.4])),
        ("in from the right", line([1.0, 0.4], [0.7, 0.4])),
        ("along the top", line([0.2, 0.0], [0.6, 0.0])),
        ("a dab at the right", vec![[0.995, 0.5]]),
        ("a dab in a corner", vec![[0.99, 0.99]]),
    ];
    for (name, stroke) in marks {
        for mode in ["remove", "clone"] {
            let dir = Scratch::new();
            let (editor, photo) = marked(&dir, &stroke);
            assert!(red(&editor, photo) > 20, "{name}");
            run(&editor, photo, "spot.add", json!({"mode": mode, "points": stroke, "size": SIZE, "feather": 0.0}));
            assert_eq!(red(&editor, photo), 0, "{name}, {mode}");
            let first = spot(&editor, photo);
            assert!((first["points"][0]["x"].as_f64().unwrap() - stroke[0][0]).abs() < 1e-9, "{name}: the app knows a spot by its first point");

            run(&editor, photo, "spot.refreshSource", json!({"index": 0}));
            assert_ne!(spot(&editor, photo)["source_offset"], first["source_offset"], "{name}, {mode}");
            assert_eq!(red(&editor, photo), 0, "{name}, {mode}: after another source");
        }
    }
}

#[test]
fn the_photo_is_searched_as_it_is_cropped_and_turned() {
    let dir = Scratch::new();
    let stroke = line([0.5, 0.4], [0.5, 0.7]);
    let (editor, photo) = marked(&dir, &stroke);
    // the mark lies on the edge of what is left
    run(&editor, photo, "crop.set", json!({"rect": [0.1, 0.1, 0.505, 0.9]}));
    run(&editor, photo, "photo.rotateRight", json!({}));
    let points: Vec<_> = stroke.iter().map(|p| [1.0 - p[1], p[0]]).collect();
    assert!(red(&editor, photo) > 20);
    run(&editor, photo, "spot.add", json!({"mode": "clone", "points": points, "size": SIZE, "feather": 0.0}));
    assert_eq!(red(&editor, photo), 0);
}

#[test]
fn what_the_engine_does_well_or_refuses_is_left_to_it() {
    let dir = Scratch::new();
    let (editor, photo) = marked(&dir, &[[0.5, 0.5]]);
    let by_engine = {
        let mut session = editor.session.lock().unwrap();
        session.execute("library.select", &json!({"ids": [photo]})).unwrap();
        session.execute("spot.add", &json!({"points": [[0.5, 0.5]], "size": SIZE})).unwrap();
        session.develop_of(PhotoId(photo)).unwrap().spots[0].source_offset
    };
    run(&editor, photo, "spot.delete", json!({"index": 0}));
    // a dab with room around it, a place the app names, and a spot too large for any place
    run(&editor, photo, "spot.add", json!({"points": [[0.5, 0.5]], "size": SIZE}));
    assert_eq!(spot(&editor, photo)["source_offset"], serde_json::to_value(by_engine).unwrap());
    for (params, source) in [
        (json!({"points": line([0.2, 0.2], [0.6, 0.2]), "source": [0.0, 0.25]}), json!({"x": 0.0, "y": 0.25})),
        (json!({"points": line([0.2, 0.2], [0.8, 0.8]), "size": 0.25}), Value::Null),
    ] {
        run(&editor, photo, "spot.delete", json!({"index": 0}));
        run(&editor, photo, "spot.add", params);
        assert_eq!(spot(&editor, photo)["source_offset"], source);
    }
    for (command, params) in
        [("spot.add", json!({"points": []})), ("spot.add", json!({"points": [["a", 1]]})), ("spot.refreshSource", json!({"index": 7}))]
    {
        assert!(editor.execute(Some(photo), command.into(), params.to_string()).is_err(), "{command} {params}");
    }
}
