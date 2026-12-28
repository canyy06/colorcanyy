//! Reading photo records from the open library.

use crate::export::size_only;
use crate::{Editor, EditorError, catch};
use lightcraft_engine::catalog::{Flag, MediaKind, Photo, PhotoId, dates};
use lightcraft_engine::export::output_size;
use lightcraft_engine::import::local_instant;
use std::cmp::Reverse;
use std::sync::PoisonError;

/// Summary of one photo in the library.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct PhotoInfo {
    pub id: u64,
    pub file_name: String,
    pub width: u32,
    pub height: u32,
    pub is_raw: bool,
    pub favorite: bool,
    pub edited: bool,
    pub revision: u64,
    /// The size after cropping and turning: what a full-size export has.
    #[uniffi(default = 0)]
    pub output_width: u32,
    #[uniffi(default = 0)]
    pub output_height: u32,
    /// When the photo was last edited, in seconds since 1970 (UTC); none for a photo that is not edited.
    #[uniffi(default = None)]
    pub edited_at: Option<u64>,
    /// When the photo was taken, by the camera's clock: "2026-07-04T12:30:00". None when the file does not say.
    #[uniffi(default = None)]
    pub captured_at: Option<String>,
}

/// The engine keeps the time the phone's clock showed, without its zone.
fn edited_at(photo: &Photo) -> Option<u64> {
    let shown = photo.edited.as_deref()?;
    // a phone that has changed zone may read a time its new zone skips: near enough to stay in the list
    let seconds = local_instant(shown).or_else(|| dates::iso_seconds(shown))?;
    u64::try_from(seconds).ok()
}

/// Without the fraction and the zone the engine may keep; none for a date without a day.
fn captured_at(photo: &Photo) -> Option<String> {
    let taken = photo.captured.as_deref()?.trim();
    let clock = dates::civil(dates::iso_seconds(taken)?);
    // a day its month does not have would come out as one of the next month
    (clock.get(..10) == taken.get(..10)).then_some(clock)
}

impl PhotoInfo {
    pub(crate) fn from_photo(photo: &Photo) -> Self {
        let (output_width, output_height) = output_size(photo, &size_only(None));
        let edited = photo.is_edited();
        Self {
            id: photo.id.0,
            file_name: photo.file_name.clone(),
            width: photo.width,
            height: photo.height,
            is_raw: photo.kind == MediaKind::Raw,
            favorite: photo.flag == Flag::Pick,
            edited,
            revision: photo.develop.hash64(),
            output_width: u32::try_from(output_width).unwrap_or(u32::MAX),
            output_height: u32::try_from(output_height).unwrap_or(u32::MAX),
            // after a reset the engine still has the old time
            edited_at: if edited { edited_at(photo) } else { None },
            captured_at: captured_at(photo),
        }
    }
}

#[uniffi::export]
impl Editor {
    /// Every photo in the library, newest first.
    pub fn photos(&self) -> Result<Vec<PhotoInfo>, EditorError> {
        catch("Editor::photos", || {
            let session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            let mut list: Vec<PhotoInfo> = session.catalog.photos().filter(|p| p.in_library()).map(|p| PhotoInfo::from_photo(p)).collect();
            list.sort_by_key(|p| Reverse(p.id));
            Ok(list)
        })
    }

    /// One photo in the library by id.
    pub fn photo(&self, photo_id: u64) -> Result<PhotoInfo, EditorError> {
        catch("Editor::photo", || {
            let session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            session
                .catalog
                .photo(PhotoId(photo_id))
                .filter(|p| p.in_library())
                .map(|p| PhotoInfo::from_photo(p))
                .ok_or_else(|| EditorError::InvalidRequest(format!("no such photo {photo_id}")))
        })
    }
}
