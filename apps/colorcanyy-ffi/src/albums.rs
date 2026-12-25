//! The albums the user made, and the photos in them.

use crate::{Editor, EditorError, PhotoInfo, catch};
use lightcraft_engine::Session;
use lightcraft_engine::catalog::{Album, AlbumId, Photo};
use std::cmp::Reverse;
use std::sync::PoisonError;

/// Summary of one album.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct AlbumInfo {
    pub id: u64,
    pub name: String,
    pub photo_count: u32,
    /// The first photo of `album_photos`; none in an empty album.
    pub cover_photo_id: Option<u64>,
}

/// Smart albums, folders and the Quick Collection are not the user's albums: the app does not show them.
fn is_shown(album: &Album) -> bool {
    !album.folder && !album.is_smart() && !album.quick
}

fn find(session: &Session, id: u64) -> Result<&Album, EditorError> {
    session.catalog.album(AlbumId(id)).filter(|a| is_shown(a)).ok_or_else(|| EditorError::InvalidRequest(format!("no such album {id}")))
}

pub(crate) fn check_album(session: &Session, id: u64) -> Result<(), EditorError> {
    find(session, id).map(|_| ())
}

fn photos_in<'a>(session: &'a Session, album: &'a Album) -> impl Iterator<Item = &'a Photo> {
    album.photos.iter().filter_map(|id| session.catalog.photo(*id)).map(|p| &**p).filter(|p| p.in_library())
}

#[uniffi::export]
impl Editor {
    /// Every album, by name.
    pub fn albums(&self) -> Result<Vec<AlbumInfo>, EditorError> {
        catch("Editor::albums", || {
            let session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            let mut list: Vec<AlbumInfo> = session
                .catalog
                .albums()
                .filter(|a| is_shown(a))
                .map(|a| AlbumInfo {
                    id: a.id.0,
                    name: a.name.clone(),
                    photo_count: u32::try_from(photos_in(&session, a).count()).unwrap_or(u32::MAX),
                    // the engine's own cover keeps naming a photo that was deleted
                    cover_photo_id: photos_in(&session, a).map(|p| p.id.0).max(),
                })
                .collect();
            list.sort_by_cached_key(|a| (a.name.to_lowercase(), a.id));
            Ok(list)
        })
    }

    /// The photos in an album, in the order of `photos`: newest first.
    pub fn album_photos(&self, album_id: u64) -> Result<Vec<PhotoInfo>, EditorError> {
        catch("Editor::album_photos", || {
            let session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            let mut list: Vec<PhotoInfo> = photos_in(&session, find(&session, album_id)?).map(PhotoInfo::from_photo).collect();
            list.sort_by_key(|p| Reverse(p.id));
            Ok(list)
        })
    }
}
