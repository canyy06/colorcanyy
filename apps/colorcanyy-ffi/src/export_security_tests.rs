//! What an export must not carry out of the phone, must not leave behind, and must not attempt.

use crate::tests::Scratch;
use crate::{Editor, EditorError, ExportFormat, ExportListener, ExportMetadata, ExportSettings, ExportStage, ExportedFile, limits};
use lightcraft_codecs::{ChromaSubsampling, EncodeImage, EncodeMeta, Samples, encode_jpeg, encode_png};
use lightcraft_engine::catalog::PhotoId;
use lightcraft_meta::{Metadata, extract, write_exif};
use serde_json::json;
use std::path::{Path, PathBuf};
use std::sync::Arc;

const FORMATS: [ExportFormat; 3] = [ExportFormat::Jpeg, ExportFormat::Png, ExportFormat::Webp];
/// Words that appear in an export only if its location does.
const PLACES: [&str; 4] = ["Qzxsublocation", "Qzxcity", "Qzxstate", "Qzxcountry"];

struct Answer(Box<dyn Fn(ExportStage) -> bool + Send + Sync>);

impl ExportListener for Answer {
    fn on_stage(&self, stage: ExportStage) -> bool {
        (self.0)(stage)
    }
}

fn go() -> Box<dyn ExportListener> {
    Box::new(Answer(Box::new(|_| true)))
}

fn settings(format: ExportFormat) -> ExportSettings {
    ExportSettings { format, quality: 90, long_edge: None, metadata: ExportMetadata::All, remove_location: true, stamp: None }
}

fn pixels(width: u32, height: u32) -> Vec<u8> {
    (0..width * height * 4).map(|i| (i % 251) as u8).collect()
}

fn import_bytes(editor: &Editor, dir: &Scratch, name: &str, bytes: &[u8]) -> u64 {
    let path = dir.path().join(name);
    std::fs::write(&path, bytes).unwrap();
    editor.import_photo(path.to_str().unwrap().into()).unwrap().photo.id
}

fn import(editor: &Editor, dir: &Scratch, width: u32, height: u32) -> u64 {
    let data = pixels(width, height);
    let png = encode_png(&EncodeImage { width, height, channels: 4, samples: Samples::U8(&data) }, &EncodeMeta::default()).unwrap();
    import_bytes(editor, dir, "holiday.png", &png)
}

fn out_dir(dir: &Scratch) -> PathBuf {
    let out = dir.path().join("out");
    std::fs::create_dir_all(&out).unwrap();
    out
}

fn export(editor: &Editor, dir: &Scratch, id: u64, settings: ExportSettings) -> Result<ExportedFile, EditorError> {
    editor.export_photo(id, settings, out_dir(dir).to_str().unwrap().into(), go())
}

fn files_in(folder: &Path) -> Vec<PathBuf> {
    std::fs::read_dir(folder).unwrap().map(|e| e.unwrap().path()).collect()
}

fn set(editor: &Editor, id: u64, command: &str, params: serde_json::Value) {
    let mut session = editor.session.lock().unwrap();
    session.execute("library.select", &json!({"ids": [id]})).unwrap();
    session.execute(command, &params).unwrap();
}

/// The location words and whether a position is written, as a reader of the file sees them.
fn location_in(bytes: &[u8]) -> (Vec<&'static str>, bool) {
    let read = extract(bytes);
    let parsed = format!("{read:?}");
    let raw = PLACES.into_iter().filter(|word| parsed.contains(word) || bytes.windows(word.len()).any(|w| w == word.as_bytes())).collect();
    (raw, read.gps.is_some())
}

#[test]
fn no_location_leaves_in_any_format_unless_asked_to() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import(&editor, &dir, 32, 24);
    let [sublocation, city, state, country] = PLACES;
    set(
        &editor,
        id,
        "photo.setMeta",
        json!({"location": sublocation, "city": city, "state": state, "country": country, "gps": [41.015, 28.979], "title": "Kept title"}),
    );
    for format in FORMATS {
        let with = export(&editor, &dir, id, ExportSettings { remove_location: false, ..settings(format) }).unwrap();
        let (words, position) = location_in(&std::fs::read(&with.path).unwrap());
        assert!(position && words == PLACES, "{format:?}: the test cannot see a location that is there: {words:?} {position}");

        for metadata in [ExportMetadata::All, ExportMetadata::AllExceptCamera] {
            let without = export(&editor, &dir, id, ExportSettings { metadata, ..settings(format) }).unwrap();
            let bytes = std::fs::read(&without.path).unwrap();
            assert_eq!(location_in(&bytes), (Vec::new(), false), "{format:?} {metadata:?}");
            assert!(format!("{:?}", extract(&bytes)).contains("Kept title"), "{format:?} {metadata:?}: the rest is still written");
        }

        let none = export(&editor, &dir, id, ExportSettings { metadata: ExportMetadata::None, remove_location: false, ..settings(format) }).unwrap();
        let bytes = std::fs::read(&none.path).unwrap();
        assert_eq!(location_in(&bytes), (Vec::new(), false), "{format:?} with no metadata");
        assert!(!format!("{:?}", extract(&bytes)).contains("Kept title"), "{format:?} with no metadata");
    }
}

#[test]
fn the_camera_is_left_out_when_asked() {
    let dir = Scratch::new();
    let editor = dir.open();
    let data = pixels(32, 24);
    let exif = write_exif(&Metadata { make: Some("Qzxmake".into()), model: Some("Qzxmodel".into()), ..Default::default() });
    let meta = EncodeMeta { exif: Some(&exif), ..Default::default() };
    let jpeg =
        encode_jpeg(&EncodeImage { width: 32, height: 24, channels: 4, samples: Samples::U8(&data) }, 90, ChromaSubsampling::S420, &meta).unwrap();
    let id = import_bytes(&editor, &dir, "camera.jpg", &jpeg);
    for format in FORMATS {
        for (metadata, expected) in [(ExportMetadata::All, true), (ExportMetadata::AllExceptCamera, false)] {
            let file = export(&editor, &dir, id, ExportSettings { metadata, ..settings(format) }).unwrap();
            let bytes = std::fs::read(&file.path).unwrap();
            let seen = format!("{:?}", extract(&bytes)).contains("Qzxm") || bytes.windows(4).any(|w| w == b"Qzxm");
            assert_eq!(seen, expected, "{format:?} {metadata:?}");
        }
    }
}

#[test]
fn an_export_names_this_app_as_its_software() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import(&editor, &dir, 32, 24);
    for format in FORMATS {
        let file = export(&editor, &dir, id, settings(format)).unwrap();
        let bytes = std::fs::read(&file.path).unwrap();
        assert_eq!(extract(&bytes).software.as_deref(), Some("ColorCanyy"), "{format:?}");
    }
}

#[test]
fn a_cancelled_or_failing_export_leaves_no_file() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import(&editor, &dir, 32, 24);
    let out = out_dir(&dir);
    for stop_at in [ExportStage::Rendering, ExportStage::Saving] {
        let listener = Box::new(Answer(Box::new(move |stage| stage != stop_at)));
        let result = editor.export_photo(id, settings(ExportFormat::Jpeg), out.to_str().unwrap().into(), listener);
        assert!(matches!(result, Err(EditorError::Cancelled(_))), "{stop_at:?}: {:?}", result.map(|f| f.path));
        assert_eq!(files_in(&out), Vec::<PathBuf>::new(), "{stop_at:?}");
    }
    let listener = Box::new(Answer(Box::new(|stage| if stage == ExportStage::Saving { panic!("listener") } else { true })));
    let result = editor.export_photo(id, settings(ExportFormat::Jpeg), out.to_str().unwrap().into(), listener);
    assert!(matches!(result, Err(EditorError::Internal(_))), "{:?}", result.map(|f| f.path));
    assert_eq!(files_in(&out), Vec::<PathBuf>::new());
    // the failure held nothing: the next export runs
    export(&editor, &dir, id, settings(ExportFormat::Jpeg)).unwrap();

    let taken = out.join("holiday_colorcanyy.png");
    std::fs::create_dir(&taken).unwrap();
    std::fs::remove_file(out.join("holiday_colorcanyy.jpg")).unwrap();
    assert!(export(&editor, &dir, id, settings(ExportFormat::Png)).is_err());
    assert_eq!(files_in(&out), [taken], "a file that could not be put in place is not left under another name");
}

#[test]
fn the_listener_may_call_the_editor() {
    let dir = Scratch::new();
    let editor: Arc<Editor> = dir.open();
    let id = import(&editor, &dir, 32, 24);
    let other = editor.clone();
    let listener = Box::new(Answer(Box::new(move |_| other.photo(id).is_ok() && other.photos().is_ok())));
    editor.export_photo(id, settings(ExportFormat::Jpeg), out_dir(&dir).to_str().unwrap().into(), listener).unwrap();
}

#[test]
fn a_request_that_makes_no_sense_is_refused() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import(&editor, &dir, 32, 24);
    let out = out_dir(&dir);
    let jpeg = || settings(ExportFormat::Jpeg);
    for (photo, settings, folder) in [
        (id + 1000, jpeg(), out.clone()),
        (id, ExportSettings { quality: 0, ..jpeg() }, out.clone()),
        (id, ExportSettings { quality: 101, ..jpeg() }, out.clone()),
        (id, ExportSettings { long_edge: Some(0), ..jpeg() }, out.clone()),
        (id, jpeg(), PathBuf::from("relative")),
        (id, jpeg(), out.join("missing")),
    ] {
        let result = editor.export_photo(photo, settings, folder.to_str().unwrap().into(), go());
        assert!(matches!(result, Err(EditorError::InvalidRequest(_))), "{folder:?}: {:?}", result.map(|f| f.path));
    }
    assert_eq!(files_in(&out), Vec::<PathBuf>::new());
}

/// The largest size offered is accepted, and one pixel more is refused before anything is rendered.
#[track_caller]
fn check_limit(editor: &Editor, dir: &Scratch, id: u64) -> u32 {
    let largest = editor.max_export_long_edge(id).unwrap().expect("this photo should not fit at full size");
    let at = |long_edge| export(editor, dir, id, ExportSettings { long_edge, ..settings(ExportFormat::Jpeg) });
    let file = at(Some(largest)).unwrap();
    assert!(file.width.max(file.height) <= largest && file.width.max(file.height) + 1 >= largest, "{largest}: {}x{}", file.width, file.height);
    for too_big in [Some(largest + 1), None, Some(u32::MAX)] {
        // a stage announced for a refused size would turn the answer into `Internal`
        let listener = Box::new(Answer(Box::new(|stage| panic!("{stage:?} for a size that is refused"))));
        let settings = ExportSettings { long_edge: too_big, ..settings(ExportFormat::Jpeg) };
        let result = editor.export_photo(id, settings, out_dir(dir).to_str().unwrap().into(), listener);
        assert!(matches!(result, Err(EditorError::OutOfMemory(_))), "{too_big:?}: {:?}", result.map(|f| (f.width, f.height)));
    }
    largest
}

#[test]
fn an_export_larger_than_the_memory_is_refused_at_the_advertised_size() {
    let dir = Scratch::new();
    let small_phone = || Editor::open(dir.path().to_str().unwrap().into(), 32 << 20).unwrap();
    let editor = small_phone();
    let id = import(&editor, &dir, 520, 520);
    let untouched = editor.session.lock().unwrap().catalog.photo(PhotoId(id)).map(|p| limits::bytes_per_output_pixel(&p.develop));
    assert_eq!(untouched, Some(30), "a photo as it was imported counts as edited");
    let whole = check_limit(&editor, &dir, id);
    // a tight crop needs the source at more than twice the output's size
    set(&editor, id, "crop.set", json!({"rect": [0.3, 0.3, 0.7, 0.7]}));
    if let Some(cropped) = editor.max_export_long_edge(id).unwrap() {
        assert!(cropped < 520);
        check_limit(&editor, &dir, id);
    }
    drop(editor);
    let roomy = dir.open();
    assert_eq!(roomy.max_export_long_edge(id).unwrap(), None);
    assert!(whole < 520);
}

/// Up to a long edge of 1280 the engine develops from its preview source, above it from the whole photo.
#[test]
fn the_advertised_size_holds_where_the_source_changes() {
    let dir = Scratch::new();
    let editor = Editor::open(dir.path().to_str().unwrap().into(), 32 << 20).unwrap();
    let id = import(&editor, &dir, 3000, 90);
    check_limit(&editor, &dir, id);
}

/// The name goes through the engine's name template: braces in it must stay as they are.
#[test]
fn an_original_name_is_not_read_as_a_template() {
    let dir = Scratch::new();
    let editor = dir.open();
    let data = pixels(8, 8);
    let png = encode_png(&EncodeImage { width: 8, height: 8, channels: 4, samples: Samples::U8(&data) }, &EncodeMeta::default()).unwrap();
    let id = import_bytes(&editor, &dir, "a{seq}{date}.png", &png);
    let file = export(&editor, &dir, id, settings(ExportFormat::Jpeg)).unwrap();
    assert_eq!(file.file_name, "a{seq}{date}_colorcanyy.jpg");
    assert_eq!(Path::new(&file.path).parent(), Some(out_dir(&dir).as_path()));
}

#[test]
fn the_name_follows_the_original_and_small_photos_are_not_enlarged() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import(&editor, &dir, 32, 24);
    for (format, extension, mime) in
        [(ExportFormat::Jpeg, "jpg", "image/jpeg"), (ExportFormat::Png, "png", "image/png"), (ExportFormat::Webp, "webp", "image/webp")]
    {
        let file = export(&editor, &dir, id, ExportSettings { long_edge: Some(4000), ..settings(format) }).unwrap();
        assert_eq!(file.file_name, format!("holiday_colorcanyy.{extension}"));
        assert_eq!(Path::new(&file.path), out_dir(&dir).join(&file.file_name));
        assert_eq!(file.mime_type, mime);
        assert_eq!((file.width, file.height), (32, 24));
        let header = lightcraft_codecs::read_header(&std::fs::read(&file.path).unwrap()).unwrap();
        assert_eq!((header.width, header.height), (32, 24));
    }
}

#[test]
fn a_webp_longer_than_the_format_allows_is_refused_before_the_work() {
    let dir = Scratch::new();
    let editor = dir.open();
    let id = import(&editor, &dir, limits::MAX_WEBP_EDGE as u32 + 100, 8);
    let stages = Arc::new(std::sync::atomic::AtomicU32::new(0));
    let seen = stages.clone();
    let listener = Answer(Box::new(move |_| seen.fetch_add(1, std::sync::atomic::Ordering::Relaxed) < u32::MAX));
    let result = editor.export_photo(id, settings(ExportFormat::Webp), out_dir(&dir).to_str().unwrap().into(), Box::new(listener));
    assert!(matches!(result, Err(EditorError::TooLarge(_))), "{result:?}");
    assert_eq!(stages.load(std::sync::atomic::Ordering::Relaxed), 0);

    let fits = ExportSettings { long_edge: Some(limits::MAX_WEBP_EDGE as u32), ..settings(ExportFormat::Webp) };
    export(&editor, &dir, id, fits).unwrap();
    export(&editor, &dir, id, settings(ExportFormat::Png)).unwrap();
}
