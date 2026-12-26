//! The user's albums, and the time a photo was last edited.

use crate::delete_security_tests::{import, stored};
use crate::history_tests::{develop, exec, run, set};
use crate::import_tests::{dng, dng_edited};
use crate::not_saved_tests::flaky_library;
use crate::tests::Scratch;
use crate::{AlbumInfo, Editor, EditorError};
use lightcraft_engine::import::local_instant;
use serde_json::{Value, json};
use std::sync::atomic::Ordering;
use std::time::{SystemTime, UNIX_EPOCH};

fn create(editor: &Editor, name: &str, ids: &[u64]) -> u64 {
    exec(editor, None, "album.create", json!({"name": name, "ids": ids})).unwrap()["id"].as_u64().unwrap()
}

/// Name, count and cover of each album, as listed.
fn listed(editor: &Editor) -> Vec<(String, u32, Option<u64>)> {
    editor.albums().unwrap().into_iter().map(|a| (a.name, a.photo_count, a.cover_photo_id)).collect()
}

fn in_album(editor: &Editor, album: u64) -> Vec<u64> {
    editor.album_photos(album).unwrap().iter().map(|p| p.id).collect()
}

fn edited_at(editor: &Editor, photo: u64) -> Option<u64> {
    let info = editor.photo(photo).unwrap();
    assert_eq!(info.edited, info.edited_at.is_some());
    info.edited_at
}

#[track_caller]
fn refused<T: std::fmt::Debug>(result: Result<T, EditorError>) {
    assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "expected InvalidRequest, got {result:?}");
}

#[test]
fn albums_are_listed_by_name_with_their_newest_photo_as_cover() {
    let dir = Scratch::new();
    let editor = dir.open();
    let [a, b, c] = [1, 2, 3].map(|n| import(&editor, &dir, &format!("{n}.png"), n));
    assert_eq!(editor.albums().unwrap(), []);
    let sea = create(&editor, "sea", &[c, a]);
    create(&editor, " Beach ", &[]);
    create(&editor, "Sea", &[b]);
    let expected = [("Beach".into(), 0, None), ("sea".into(), 2, Some(c)), ("Sea".into(), 1, Some(b))];
    assert_eq!(listed(&editor), expected);
    assert_eq!(in_album(&editor, sea), [c, a]);

    // added last, but older than c in the library
    exec(&editor, None, "album.addPhotos", json!({"id": sea, "ids": [b, a]})).unwrap();
    assert_eq!(in_album(&editor, sea), [c, b, a]);
    let all = editor.photos().unwrap();
    assert_eq!(editor.album_photos(sea).unwrap(), all, "the same records as in photos()");
    drop(editor);
    assert_eq!(in_album(&dir.open(), sea), [c, b, a]);
}

#[test]
fn a_photo_that_leaves_the_album_or_the_library_is_no_longer_counted_or_its_cover() {
    let dir = Scratch::new();
    let editor = dir.open();
    let [a, b, c] = [1, 2, 3].map(|n| import(&editor, &dir, &format!("{n}.png"), n));
    let album = create(&editor, "Sea", &[a, b, c]);
    exec(&editor, None, "album.removePhotos", json!({"id": album, "ids": [c]})).unwrap();
    assert_eq!(listed(&editor), [("Sea".into(), 2, Some(b))]);
    editor.delete_photos(vec![b]).unwrap();
    assert_eq!(listed(&editor), [("Sea".into(), 1, Some(a))]);
    editor.delete_photos(vec![a]).unwrap();
    assert_eq!(listed(&editor), [("Sea".into(), 0, None)]);
    assert_eq!(in_album(&editor, album), [0; 0]);
}

/// The app cannot make these, but the library format has them.
#[test]
fn only_the_users_own_albums_can_be_seen_or_changed() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    let own = create(&editor, "Sea", &[photo]);
    let hidden: Vec<u64> = {
        let mut session = editor.session.lock().unwrap();
        session.execute("album.createSmart", &json!({"name": "Smart", "rules": {"text": "a"}})).unwrap();
        session.execute("album.create", &json!({"name": "Folder", "folder": true})).unwrap();
        session.execute("album.toggleTarget", &json!({"ids": [photo]})).unwrap();
        session.catalog.albums().map(|a| a.id.0).filter(|id| *id != own).collect()
    };
    assert_eq!(hidden.len(), 3);
    assert_eq!(editor.albums().unwrap(), [AlbumInfo { id: own, name: "Sea".into(), photo_count: 1, cover_photo_id: Some(photo) }]);
    for id in hidden.into_iter().chain([own + 1000]) {
        refused(editor.album_photos(id));
        refused(exec(&editor, None, "album.rename", json!({"id": id, "name": "Mine"})));
        refused(exec(&editor, None, "album.delete", json!({"id": id})));
        refused(exec(&editor, None, "album.addPhotos", json!({"id": id, "ids": [photo]})));
        refused(exec(&editor, None, "album.removePhotos", json!({"id": id, "ids": [photo]})));
    }
    assert_eq!(editor.session.lock().unwrap().catalog.albums().count(), 4);
}

#[test]
fn an_album_is_renamed_by_the_rules_for_names() {
    let dir = Scratch::new();
    let editor = dir.open();
    let album = create(&editor, "Sea", &[]);
    exec(&editor, None, "album.rename", json!({"id": album, "name": "  Deniz "})).unwrap();
    assert_eq!(listed(&editor), [("Deniz".into(), 0, None)]);
    for name in [json!(""), json!("  "), json!("x".repeat(101)), Value::Null] {
        refused(exec(&editor, None, "album.rename", json!({"id": album, "name": name})));
    }
    for name in ["", "  ", &"x".repeat(101)] {
        refused(exec(&editor, None, "album.create", json!({"name": name})));
    }
    refused(exec(&editor, None, "album.rename", json!({"name": "No album"})));
    assert_eq!(listed(&editor), [("Deniz".into(), 0, None)]);
}

#[test]
fn deleting_an_album_keeps_its_photos_and_the_other_albums() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    let copy = stored(&editor, photo);
    let (sea, city) = (create(&editor, "Sea", &[photo]), create(&editor, "City", &[photo]));
    // the engine deletes several albums by `ids`, which everywhere else names photos
    refused(exec(&editor, None, "album.delete", json!({"ids": [sea, city]})));
    refused(exec(&editor, None, "album.delete", json!({"id": sea, "ids": [photo]})));
    refused(exec(&editor, None, "album.delete", json!({})));
    assert_eq!(editor.albums().unwrap().len(), 2);

    exec(&editor, None, "album.delete", json!({"id": sea})).unwrap();
    assert_eq!(listed(&editor), [("City".into(), 1, Some(photo))]);
    refused(editor.album_photos(sea));
    assert!(copy.exists() && editor.photo(photo).is_ok());
    drop(editor);
    assert_eq!(listed(&dir.open()), [("City".into(), 1, Some(photo))]);
}

#[test]
fn an_album_change_that_cannot_be_written_is_there_and_waits() {
    let dir = Scratch::new();
    let (editor, store) = flaky_library(&dir);
    let (sea, city) = (create(&editor, "Sea", &[]), create(&editor, "City", &[]));
    store.fail.store(true, Ordering::SeqCst);
    let results =
        [exec(&editor, None, "album.rename", json!({"id": sea, "name": "Deniz"})), exec(&editor, None, "album.delete", json!({"id": city}))];
    assert!(results.iter().all(|r| matches!(r, Err(EditorError::NotSaved(_)))), "{results:?}");
    assert_eq!(listed(&editor), [("Deniz".into(), 0, None)]);
}

#[test]
fn the_edit_time_is_the_time_now_in_utc() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    let now = || SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_secs();
    assert_eq!(edited_at(&editor, photo), None);
    let before = now();
    set(&editor, photo, "light.exposure", 1.0);
    let at = edited_at(&editor, photo).unwrap();
    assert!((before..=now()).contains(&at), "{before} <= {at}");
    drop(editor);
    assert_eq!(edited_at(&dir.open(), photo), Some(at));
}

#[test]
fn every_edit_moves_the_time_and_favorites_and_albums_do_not() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    // the clock stands still at `minute` past noon
    let clock = |minute: u32| {
        let time = format!("2026-07-04T12:{minute:02}:00");
        let seconds = u64::try_from(local_instant(&time).unwrap()).unwrap();
        editor.session.lock().unwrap().clock = Box::new(move || time.clone());
        Some(seconds)
    };
    let edits: [(&str, Value); 6] = [
        ("develop.set", json!({"control": "light.exposure", "value": 1.0})),
        ("photo.rotateLeft", json!({})),
        ("crop.set", json!({"rect": [0.1, 0.1, 0.9, 0.9]})),
        ("mask.add", json!({"kind": "linear"})),
        ("spot.add", json!({"points": [[0.4, 0.4]], "size": 0.1})),
        ("history.previous", json!({})),
    ];
    let mut minute = 0;
    for (command, params) in edits {
        minute += 1;
        let time = clock(minute);
        let before = develop(&editor, photo);
        run(&editor, photo, command, params);
        assert!(develop(&editor, photo) != before, "{command} changed nothing");
        assert_eq!(edited_at(&editor, photo), time, "{command}");
    }
    let time = clock(30);
    editor.apply_preset(photo, "lc.warm-glow".into(), 100).unwrap();
    assert_eq!(edited_at(&editor, photo), time);

    clock(40);
    run(&editor, photo, "photo.flag", json!({"flag": "pick"}));
    create(&editor, "Sea", &[photo]);
    assert_eq!(edited_at(&editor, photo), time);
}

/// The engine may give a raw photo settings of its own; only the ones another program left in the file are edits.
#[test]
fn a_photo_that_comes_with_edits_was_edited_when_it_was_added() {
    let dir = Scratch::new();
    let editor = dir.open();
    let add = |name: &str, bytes: Vec<u8>| {
        let path = dir.path().join(name);
        std::fs::write(&path, bytes).unwrap();
        editor.import_photo(path.to_str().unwrap().into()).unwrap().photo.id
    };
    let light = |x: usize, y: usize| (x * 400 + y * 300) as u16;
    let plain = add("plain.dng", dng(64, 48, [0.5, 1.0, 0.7]));
    let edited = add("edited.dng", dng_edited(64, 48, 0.0, r#"crs:Exposure2012="+1.00""#, "", light));
    assert_eq!(edited_at(&editor, plain), None);
    assert!(edited_at(&editor, edited).is_some());
}

#[test]
fn a_photo_without_edits_has_no_edit_time_even_after_it_had_one() {
    let dir = Scratch::new();
    let editor = dir.open();
    let photo = import(&editor, &dir, "a.png", 1);
    set(&editor, photo, "light.exposure", 1.0);
    run(&editor, photo, "history.previous", json!({}));
    assert_eq!(edited_at(&editor, photo), None);
    run(&editor, photo, "history.next", json!({}));
    assert!(edited_at(&editor, photo).is_some());
    run(&editor, photo, "develop.reset", json!({}));
    assert_eq!(edited_at(&editor, photo), None);
}
