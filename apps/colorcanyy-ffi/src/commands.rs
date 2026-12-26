//! The engine commands the app may run. The engine also has commands that download files; the app has no
//! network access and must never reach them, so this is an allow-list (COLORCANYY.md §6.4).

use crate::EditorError;
use lightcraft_engine::Session;

/// Which photos an allowed command operates on.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Needs {
    /// The single active photo.
    Photo,
    /// One or more photos, named by `photo_id` or `params["ids"]`.
    Photos,
    /// No photo selection required.
    Nothing,
}

pub(crate) const ALLOWED: &[(&str, Needs)] = &[
    ("library.filter", Needs::Nothing),
    ("library.sort", Needs::Nothing),
    ("album.create", Needs::Nothing),
    ("album.addPhotos", Needs::Photos),
    ("album.removePhotos", Needs::Photos),
    ("album.rename", Needs::Nothing),
    ("album.delete", Needs::Nothing),
    ("photo.flag", Needs::Photos),
    ("photo.rotateLeft", Needs::Photos),
    ("photo.rotateRight", Needs::Photos),
    ("photo.flipHorizontal", Needs::Photos),
    ("photo.flipVertical", Needs::Photos),
    ("develop.controls", Needs::Nothing),
    ("develop.get", Needs::Photo),
    ("develop.beginInteraction", Needs::Photo),
    ("develop.set", Needs::Photo),
    ("develop.endInteraction", Needs::Photo),
    ("develop.curve", Needs::Photo),
    ("develop.wbPick", Needs::Photo),
    ("develop.treatment", Needs::Photo),
    ("develop.copy", Needs::Photo),
    ("develop.paste", Needs::Photos),
    ("develop.resetControl", Needs::Photo),
    ("develop.reset", Needs::Photos),
    ("crop.set", Needs::Photo),
    ("crop.straighten", Needs::Photo),
    ("crop.aspect", Needs::Photo),
    ("crop.autoStraighten", Needs::Photo),
    ("crop.reset", Needs::Photo),
    ("preset.create", Needs::Photo),
    ("preset.favorite", Needs::Nothing),
    ("preset.rename", Needs::Nothing),
    ("preset.delete", Needs::Nothing),
    ("mask.add", Needs::Photo),
    ("mask.addComponent", Needs::Photo),
    ("mask.brushStroke", Needs::Photo),
    ("mask.adjust", Needs::Photo),
    ("mask.update", Needs::Photo),
    ("mask.delete", Needs::Photo),
    ("mask.rename", Needs::Photo),
    ("mask.component", Needs::Photo),
    ("spot.add", Needs::Photo),
    ("spot.update", Needs::Photo),
    ("spot.refreshSource", Needs::Photo),
    ("spot.delete", Needs::Photo),
    ("redeye.add", Needs::Photo),
    ("redeye.delete", Needs::Photo),
    ("history.list", Needs::Photo),
    ("history.previous", Needs::Photo),
    ("history.next", Needs::Photo),
    ("history.restore", Needs::Photo),
];

/// The only commands that may be given an `id`: theirs names an album, a preset or a mask. Everywhere else the engine
/// reads `id` as the photo, past the selection.
pub(crate) const TAKES_ID: &[&str] = &[
    "album.addPhotos",
    "album.removePhotos",
    "album.rename",
    "album.delete",
    "preset.favorite",
    "preset.rename",
    "preset.delete",
    "mask.addComponent",
    "mask.brushStroke",
    "mask.adjust",
    "mask.update",
    "mask.delete",
    "mask.rename",
    "mask.component",
];

pub(crate) fn lookup(id: &str) -> Option<Needs> {
    ALLOWED.iter().find(|(name, _)| *name == id).map(|(_, needs)| *needs)
}

/// The longest name, in characters.
pub(crate) const MAX_NAME: usize = 100;

/// A name the user typed, without the space around it. The engine would take an empty one.
pub(crate) fn clean_name(name: &str) -> Result<String, EditorError> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > MAX_NAME {
        return Err(EditorError::InvalidRequest(format!("a name has 1 to {MAX_NAME} characters")));
    }
    Ok(name.into())
}

/// Whether the active photo's history has a step where `history.previous` or `history.next` would go. The engine
/// refuses the command when it has none.
pub(crate) fn has_step(session: &Session, command: &str) -> bool {
    let Some(photo) = session.active().and_then(|id| session.catalog.photo(id)) else { return false };
    photo.history_index().is_some_and(|at| if command == "history.previous" { at > 0 } else { at + 1 < photo.history.len() })
}
