use super::*;
use serde_json::Value;
use std::path::PathBuf;
use std::sync::atomic::{AtomicU32, Ordering};

const BUDGET: u64 = 256 << 20;

/// A new empty folder, removed at the end of the test.
pub(crate) struct Scratch(PathBuf);

impl Scratch {
    pub(crate) fn new() -> Self {
        static NEXT: AtomicU32 = AtomicU32::new(0);
        let n = NEXT.fetch_add(1, Ordering::Relaxed);
        let dir = std::env::temp_dir().join(format!("colorcanyy-ffi-{}-{n}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        Self(dir)
    }

    pub(crate) fn path(&self) -> &std::path::Path {
        &self.0
    }

    pub(crate) fn open(&self) -> Arc<Editor> {
        Editor::open(self.0.to_str().unwrap().into(), BUDGET).unwrap()
    }

    /// The library as the next start finds it when Android kills the app now: what is on disk, without what closing saves.
    pub(crate) fn open_as_after_a_kill(&self) -> Arc<Editor> {
        let killed = self.0.join("killed");
        std::fs::create_dir_all(killed.join("library")).unwrap();
        for name in ["catalog.snap", "catalog.log"] {
            let _ = std::fs::copy(self.0.join("library").join(name), killed.join("library").join(name));
        }
        Editor::open(killed.to_str().unwrap().into(), BUDGET).unwrap()
    }
}

impl Drop for Scratch {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.0);
    }
}

fn run(editor: &Editor, photo: Option<u64>, command: &str, params: &str) -> Value {
    serde_json::from_str(&editor.execute(photo, command.into(), params.into()).unwrap()).unwrap()
}

fn albums(editor: &Editor) -> Vec<String> {
    editor.session.lock().unwrap().catalog.albums().map(|a| a.name.clone()).collect()
}

#[track_caller]
fn assert_refused<T>(result: Result<T, EditorError>) {
    match result {
        Err(EditorError::InvalidRequest(_)) => {}
        Err(e) => panic!("expected InvalidRequest, got {e:?}"),
        Ok(_) => panic!("expected InvalidRequest, got success"),
    }
}

#[test]
fn engine_version_is_the_engines_own() {
    let version = engine_version();
    assert!(!version.is_empty());
    let agent = lightcraft_engine::map::source::USER_AGENT;
    assert!(agent.starts_with(&format!("LightCraft/{version} ")), "{version} is not the version in {agent}");
}

#[test]
fn an_album_is_still_there_after_reopening() {
    let dir = Scratch::new();
    let editor = dir.open();
    run(&editor, None, "album.create", r#"{"name": "Holiday"}"#);
    drop(editor);

    assert_eq!(albums(&dir.open()), ["Holiday"]);
}

#[test]
fn a_library_that_is_already_open_is_refused_and_keeps_its_edits() {
    let dir = Scratch::new();
    let first = dir.open();
    let second = Editor::open(dir.0.to_str().unwrap().into(), BUDGET);
    assert!(matches!(second, Err(EditorError::LibraryInUse(_))));

    run(&first, None, "album.create", r#"{"name": "Holiday"}"#);
    drop(first);
    assert_eq!(albums(&dir.open()), ["Holiday"]);
}

/// The sort order is one of the things the engine writes only when a library is closed.
#[test]
fn closing_saves_what_is_written_only_on_close() {
    let dir = Scratch::new();
    let editor = dir.open();
    let before = editor.session.lock().unwrap().sort;
    run(&editor, None, "library.sort", r#"{"key": "fileName", "ascending": true}"#);
    let chosen = editor.session.lock().unwrap().sort;
    assert_ne!(chosen, before);
    drop(editor);
    assert_eq!(dir.open().session.lock().unwrap().sort, chosen);
}

#[test]
fn a_folder_that_is_not_absolute_is_refused_and_not_created() {
    for dir in ["", "colorcanyy-relative"] {
        assert_refused(Editor::open(dir.into(), BUDGET));
    }
    assert!(!std::path::Path::new("colorcanyy-relative").exists());
    assert!(!std::path::Path::new("library").exists());
}

#[test]
fn an_allowed_command_answers_with_json() {
    let dir = Scratch::new();
    let controls = run(&dir.open(), None, "develop.controls", "{}");
    assert!(controls.as_array().unwrap().iter().any(|c| c["id"] == "light.exposure"));
}

#[test]
fn commands_outside_the_list_are_refused() {
    let dir = Scratch::new();
    let editor = dir.open();
    let downloads = lightcraft_engine::command_specs().iter().map(|s| s.id).filter(|id| id.to_lowercase().contains("download"));
    let mut tried = 0;
    for id in downloads.chain(["no.such.command", "", "DEVELOP.CONTROLS"]) {
        assert_refused(editor.execute(None, id.into(), "{}".into()));
        tried += 1;
    }
    assert!(tried > 5, "the engine's download commands were not found");
}

#[test]
fn every_listed_command_exists_in_the_engine() {
    assert!(!commands::ALLOWED.is_empty());
    for (id, _) in commands::ALLOWED {
        assert!(lightcraft_engine::command_specs().iter().any(|s| s.id == *id), "the engine has no command {id}");
    }
}

#[test]
fn parameters_that_are_not_a_json_object_are_refused() {
    let dir = Scratch::new();
    let editor = dir.open();
    for params in ["", "{", "[]", "null", "\"x\"", &"[".repeat(100_000), &format!("{{\"a\":{}", "[".repeat(100_000))] {
        assert_refused(editor.execute(None, "develop.controls".into(), params.into()));
    }
}

#[cfg(feature = "bench")]
#[test]
fn the_bench_image_has_four_bytes_per_pixel() {
    let image = bench::bench_image(30, 20);
    assert_eq!((image.width, image.height, image.rgba.len()), (30, 20, 2400));
}
