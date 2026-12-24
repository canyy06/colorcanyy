//! Reading photo records from the open library.

use crate::{Editor, EditorError, catch};
use lightcraft_engine::catalog::{Flag, MediaKind, Photo, PhotoId};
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
}

impl PhotoInfo {
    pub(crate) fn from_photo(photo: &Photo) -> Self {
        Self {
            id: photo.id.0,
            file_name: photo.file_name.clone(),
            width: photo.width,
            height: photo.height,
            is_raw: photo.kind == MediaKind::Raw,
            favorite: photo.flag == Flag::Pick,
            edited: photo.is_edited(),
            revision: photo.develop.hash64(),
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
