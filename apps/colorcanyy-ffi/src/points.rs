//! Moving points between the photo as shown and the photo as its commands count it: not cropped, and for masks also
//! before the lens correction, which only the engine knows.

use crate::{Editor, EditorError, catch, check_photo};
use lightcraft_engine::catalog::PhotoId;
use lightcraft_engine::pipeline::geometry::{Frame, MaskMap};
use lightcraft_geom::Point;
use std::sync::PoisonError;

/// A point as parts of the width and the height: (0, 0) is the top left corner, (1, 1) the bottom right one. A point
/// beside the photo lies outside 0..1.
#[derive(Clone, Copy, Debug, PartialEq, uniffi::Record)]
pub struct ImagePoint {
    pub x: f64,
    pub y: f64,
}

/// Which commands the points are for.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum PointSpace {
    /// `mask.*` and `develop.wbPick`: the photo before its lens correction.
    Mask,
    /// `spot.*` and `redeye.*`: the photo after it. The engine looks for a red eye before the correction, so away from
    /// the middle of a corrected raw photo it can miss the eye with either space.
    Retouch,
}

impl Editor {
    /// The geometry the photo is rendered with now. The library is held only to look the photo up.
    fn frame(&self, photo_id: u64, space: PointSpace) -> Result<Frame, EditorError> {
        let (photo, lens) = {
            let session = self.session.lock().unwrap_or_else(PoisonError::into_inner);
            check_photo(&session, photo_id)?;
            let id = PhotoId(photo_id);
            (session.catalog.photo(id).cloned(), session.source_info(id).lens)
        };
        let photo = photo.ok_or_else(|| EditorError::InvalidRequest(format!("no such photo {photo_id}")))?;
        let frame = Frame::with_lens(photo.width.max(1) as usize, photo.height.max(1) as usize, &photo.develop, true, lens.as_ref());
        Ok(frame.for_mask(space == PointSpace::Mask).into_owned())
    }
}

fn check_points(points: &[ImagePoint]) -> Result<(), EditorError> {
    if points.iter().all(|p| p.x.is_finite() && p.y.is_finite()) {
        Ok(())
    } else {
        Err(EditorError::InvalidRequest("a point must be two numbers".into()))
    }
}

/// Whether the way from the photo's middle to `at` leads towards the same point of the photo at its start and at its
/// end. Far beside the photo a lens correction can fold over, and its inverse then finds a place past the fold or on
/// the opposite side.
fn lies_outwards(to_photo: &MaskMap, middle: Point, at: Point) -> bool {
    let on_photo = |part: f64| to_photo.apply(Point::new(middle.x + (at.x - middle.x) * part, middle.y + (at.y - middle.y) * part));
    let (start, end) = (on_photo(0.0), on_photo(1.0));
    let towards = |a: Point, b: Point| (b.x - a.x) * (end.x - start.x) + (b.y - a.y) * (end.y - start.y) >= 0.0;
    towards(start, on_photo(1e-3)) && towards(on_photo(1.0 - 1e-3), end)
}

#[uniffi::export]
impl Editor {
    /// Points of the photo as shown, cropped and turned, as the commands of `space` take them. Nothing is cut to 0..1.
    pub fn to_photo(&self, photo_id: u64, points: Vec<ImagePoint>, space: PointSpace) -> Result<Vec<ImagePoint>, EditorError> {
        catch("Editor::to_photo", || {
            check_points(&points)?;
            let map = self.frame(photo_id, space)?.out_to_mask(1, 1);
            Ok(points
                .into_iter()
                .map(|p| {
                    let at = map.apply(Point::new(p.x, p.y));
                    ImagePoint { x: at.x, y: at.y }
                })
                .collect())
        })
    }

    /// The way back from [`Editor::to_photo`]. A point outside the crop lies outside 0..1; none at all is where the
    /// lens correction leaves no place for it.
    pub fn to_screen(&self, photo_id: u64, points: Vec<ImagePoint>, space: PointSpace) -> Result<Vec<Option<ImagePoint>>, EditorError> {
        catch("Editor::to_screen", || {
            check_points(&points)?;
            let frame = self.frame(photo_id, space)?;
            let (map, back) = (frame.mask_to_out(1, 1), frame.out_to_mask(1, 1));
            let Some(middle) = map(Point::new(0.5, 0.5)) else { return Ok(vec![None; points.len()]) };
            Ok(points
                .into_iter()
                .map(|p| map(Point::new(p.x, p.y)).filter(|at| lies_outwards(&back, middle, *at)).map(|at| ImagePoint { x: at.x, y: at.y }))
                .collect())
        })
    }
}
