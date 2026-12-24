//! Points between the shown photo and the photo its commands count on: checked against where a render really draws them.

use crate::delete_security_tests::import;
use crate::import_tests::dng_with_lens;
use crate::tests::Scratch;
use crate::{Editor, EditorError, ImagePoint, PixelImage, PointSpace, PreviewRequest};
use serde_json::{Value, json};
use std::sync::Arc;

const SPACES: [PointSpace; 2] = [PointSpace::Mask, PointSpace::Retouch];

fn at(x: f64, y: f64) -> ImagePoint {
    ImagePoint { x, y }
}

fn run(editor: &Editor, photo: u64, command: &str, params: Value) -> Value {
    serde_json::from_str(&editor.execute(Some(photo), command.into(), params.to_string()).unwrap()).unwrap()
}

/// A raw photo with a lens correction, cropped, straightened, turned and mirrored.
fn framed_raw(dir: &Scratch) -> (Arc<Editor>, u64) {
    let editor = dir.open();
    let path = dir.path().join("lens.dng");
    std::fs::write(&path, dng_with_lens(480, 320, [0.5, 1.0, 0.7], -0.12)).unwrap();
    let photo = editor.import_photo(path.to_str().unwrap().into()).unwrap().photo.id;
    run(&editor, photo, "crop.set", json!({"rect": [0.1, 0.15, 0.8, 0.9]}));
    run(&editor, photo, "crop.straighten", json!({"angle": 6.0}));
    run(&editor, photo, "photo.rotateRight", json!({}));
    run(&editor, photo, "photo.flipHorizontal", json!({}));
    (editor, photo)
}

fn show(editor: &Editor, photo_id: u64, mask_overlay: Option<u32>) -> PixelImage {
    editor.render_preview(PreviewRequest { photo_id, max_width: 400, max_height: 400, draft: false, before: false, mask_overlay }).unwrap()
}

/// The middle of the pixels in which two renders clearly differ.
fn middle_of_change(a: &PixelImage, b: &PixelImage) -> ImagePoint {
    assert_eq!((a.width, a.height), (b.width, b.height));
    let (mut x, mut y, mut n) = (0.0, 0.0, 0.0);
    for (i, (p, q)) in a.rgba.chunks(4).zip(b.rgba.chunks(4)).enumerate() {
        if p.iter().zip(q).any(|(p, q)| p.abs_diff(*q) > 12) {
            x += f64::from(i as u32 % a.width) + 0.5;
            y += f64::from(i as u32 / a.width) + 0.5;
            n += 1.0;
        }
    }
    assert!(n > 20.0, "only {n} pixels changed");
    at(x / n / f64::from(a.width), y / n / f64::from(a.height))
}

/// How many pixels of the 400 pixel preview lie between two points.
fn apart(a: ImagePoint, b: ImagePoint) -> f64 {
    ((a.x - b.x) * 400.0).hypot((a.y - b.y) * 400.0)
}

const TAPS: [ImagePoint; 3] = [ImagePoint { x: 0.2, y: 0.15 }, ImagePoint { x: 0.8, y: 0.3 }, ImagePoint { x: 0.3, y: 0.85 }];

#[test]
fn points_come_back_from_a_cropped_and_straightened_raw_with_a_lens_correction() {
    let dir = Scratch::new();
    let (editor, photo) = framed_raw(&dir);
    let shown: Vec<ImagePoint> = (-3..=13).flat_map(|x| (-3..=13).map(move |y| at(f64::from(x) / 10.0, f64::from(y) / 10.0))).collect();
    for space in SPACES {
        let on_photo = editor.to_photo(photo, shown.clone(), space).unwrap();
        assert!(on_photo.iter().any(|p| p.x > 1.0) && on_photo.iter().any(|p| p.y < 0.0), "{space:?}: points beside the photo stay there");
        let back = editor.to_screen(photo, on_photo, space).unwrap();
        for (from, to) in shown.iter().zip(back) {
            assert!(to.is_some_and(|to| apart(*from, to) < 0.01), "{space:?}: {from:?} came back as {to:?}");
        }
    }
    let [mask, retouch] = SPACES.map(|space| editor.to_photo(photo, TAPS.to_vec(), space).unwrap());
    let moved: Vec<f64> = mask.iter().zip(retouch).map(|(a, b)| apart(*a, b)).collect();
    assert!(moved.iter().any(|m| *m > 3.0), "the lens correction moves too little to be tested: {moved:?}");
}

/// Far beside the photo a lens correction can fold over, and its inverse then finds places on the wrong side of the photo.
#[test]
fn a_point_far_beside_the_photo_is_shown_on_its_own_side_or_not_at_all() {
    let dir = Scratch::new();
    let (editor, photo) = framed_raw(&dir);
    let mut nowhere = 0;
    for (dx, dy) in [(0.5, 0.5), (0.5, -0.5), (-0.5, 0.0), (0.0, 0.5), (-0.3, -0.5)] {
        let ray: Vec<ImagePoint> = (0..=50).map(|i| f64::from(i) / 10.0).map(|r| at(0.5 + r * dx, 0.5 + r * dy)).collect();
        let shown = editor.to_screen(photo, ray, PointSpace::Mask).unwrap();
        let (middle, near) = (shown[0].unwrap(), shown[5].unwrap());
        assert!(shown[..=10].iter().all(Option::is_some), "a point on the photo has no place");
        let mut last = -1.0;
        for p in shown.iter().flatten() {
            let along = (p.x - middle.x) * (near.x - middle.x) + (p.y - middle.y) * (near.y - middle.y);
            assert!(along > last, "{p:?} is not further out than the point before it");
            last = along;
        }
        nowhere += shown.iter().filter(|p| p.is_none()).count();
    }
    assert!(nowhere > 0, "the correction never folds over: this checks nothing");
}

#[test]
fn a_brush_paints_where_the_shown_photo_was_touched() {
    let dir = Scratch::new();
    let (editor, photo) = framed_raw(&dir);
    for tap in TAPS {
        let p = editor.to_photo(photo, vec![tap], PointSpace::Mask).unwrap()[0];
        run(&editor, photo, "mask.add", json!({"kind": "brush"}));
        let mask = run(&editor, photo, "mask.brushStroke", json!({"points": [[p.x, p.y]], "size": 0.04, "feather": 0.0}))["activeMask"].clone();
        let painted = middle_of_change(&show(&editor, photo, None), &show(&editor, photo, mask.as_u64().map(|id| id as u32)));
        assert!(apart(tap, painted) < 1.5, "touched {tap:?}, painted {painted:?}");

        // and a handle drawn from the stored mask is there too
        let stored = &run(&editor, photo, "develop.get", json!({}))["masks"][0]["components"][0]["shape"]["strokes"][0]["points"][0];
        let stored = at(stored["x"].as_f64().unwrap(), stored["y"].as_f64().unwrap());
        let handle = editor.to_screen(photo, vec![stored], PointSpace::Mask).unwrap()[0].unwrap();
        assert!(apart(tap, handle) < 0.01, "touched {tap:?}, handle {handle:?}");
        run(&editor, photo, "mask.delete", json!({"id": mask}));
    }
}

#[test]
fn a_spot_lies_where_the_shown_photo_was_touched() {
    let dir = Scratch::new();
    let (editor, photo) = framed_raw(&dir);
    let without = show(&editor, photo, None);
    for tap in TAPS {
        let p = editor.to_photo(photo, vec![tap], PointSpace::Retouch).unwrap()[0];
        run(&editor, photo, "spot.add", json!({"mode": "clone", "points": [[p.x, p.y]], "size": 0.04, "feather": 0.0, "source": [0.1, 0.0]}));
        let spot = middle_of_change(&without, &show(&editor, photo, None));
        assert!(apart(tap, spot) < 1.5, "touched {tap:?}, spot {spot:?}");
        run(&editor, photo, "spot.delete", json!({"index": 0}));
    }
}

#[test]
fn an_unedited_photo_keeps_its_points_also_beside_it() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    let points = [at(0.25, 0.5), at(-0.5, 1.75)];
    for space in SPACES {
        for (p, q) in points.iter().zip(editor.to_photo(photo, points.to_vec(), space).unwrap()) {
            assert!(apart(*p, q) < 1e-6);
        }
        for (p, q) in points.iter().zip(editor.to_screen(photo, points.to_vec(), space).unwrap()) {
            assert!(apart(*p, q.unwrap()) < 1e-6);
        }
    }
}

#[test]
fn an_unknown_photo_or_a_point_that_is_no_number_is_an_invalid_request() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    for (photo, point) in [(photo + 1, at(0.5, 0.5)), (photo, at(f64::NAN, 0.5)), (photo, at(0.5, f64::INFINITY))] {
        assert!(matches!(editor.to_photo(photo, vec![point], PointSpace::Mask), Err(EditorError::InvalidRequest(_))));
        assert!(matches!(editor.to_screen(photo, vec![point], PointSpace::Mask), Err(EditorError::InvalidRequest(_))));
    }
}

/// They are called while a finger moves: what an import, an export and a zoomed render hold must not stop them.
#[test]
fn points_do_not_wait_for_a_render_or_an_import() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    let _busy = (editor.files.lock().unwrap(), editor.regions.lock().unwrap(), editor.exports.lock().unwrap());
    let (done, waiting) = std::sync::mpsc::channel();
    let other = editor.clone();
    std::thread::spawn(move || {
        other.to_photo(photo, vec![at(0.5, 0.5)], PointSpace::Mask).unwrap();
        other.to_screen(photo, vec![at(0.5, 0.5)], PointSpace::Mask).unwrap();
        done.send(()).unwrap();
    });
    waiting.recv_timeout(std::time::Duration::from_secs(60)).unwrap();
}
