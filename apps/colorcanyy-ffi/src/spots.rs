//! Where a repair takes its pixels from. The engine looks at the first point of a stroke only: it finds no place when
//! the stroke begins at the photo's edge, and in the middle of the photo one that often lies on the stroke itself, so
//! that a scratch is repaired with the scratch. The bridge looks at the whole stroke and tells the engine the place.

use lightcraft_engine::Session;
use lightcraft_engine::develop::{Spot, SpotMode};
use lightcraft_engine::media::SourceLevel;
use lightcraft_engine::pipeline::{frame_for, negative, spots};
use lightcraft_geom::Point;
use serde_json::{Map, Value, json};

/// The long edge of the small render that places are compared on, as large as the engine's.
const PROXY: usize = 512;
/// How many points of a stroke are compared with a place; a longer one is looked at in steps.
const PROBES: usize = 64;

type Px = (f32, f32);

fn plus(a: Px, b: Px) -> Px {
    (a.0 + b.0, a.1 + b.1)
}

fn apart(a: Px, b: Px) -> f32 {
    (a.0 - b.0).hypot(a.1 - b.1)
}

/// `spot.add` without a `source`, and `spot.refreshSource`, for the active photo with the place this finds. Everything
/// else, and what the engine refuses, stays as it is.
pub(crate) fn for_engine(session: &mut Session, command: String, mut params: Map<String, Value>) -> (String, Map<String, Value>) {
    match command.as_str() {
        "spot.add" if params.get("source").is_none_or(Value::is_null) => {
            let number = |value: Option<&Value>| value.and_then(Value::as_f64);
            let points = params.get("points").and_then(Value::as_array).into_iter().flatten();
            let default = Spot::default();
            let spot = Spot {
                mode: params.get("mode").and_then(|mode| serde_json::from_value(mode.clone()).ok()).unwrap_or(default.mode),
                points: points.filter_map(|p| Some(Point::new(number(p.get(0))?, number(p.get(1))?))).collect(),
                // the engine keeps it in these bounds
                size: number(params.get("size")).unwrap_or(default.size).clamp(0.001, 0.25),
                ..default
            };
            if let Some(source) = find(session, &spot) {
                params.insert("source".into(), json!([source.x, source.y]));
            }
            (command, params)
        }
        "spot.refreshSource" => {
            let index = params.get("index").and_then(Value::as_u64).and_then(|i| usize::try_from(i).ok()).or(session.active_spot);
            let develop = session.active().and_then(|id| session.develop_of(id));
            let spot = index.and_then(|i| develop?.spots.get(i).cloned());
            let Some(source) = spot.and_then(|spot| find(session, &spot)) else { return (command, params) };
            params.insert("source".into(), json!([source.x, source.y]));
            ("spot.update".into(), params)
        }
        _ => (command, params),
    }
}

/// The offset from `spot` to the place that looks most like what is around it, on the photo as it is shown and clear of
/// the spot, and not the one it has. `None` leaves it to the engine: for a dab with room around it, and when there is no such place.
fn find(session: &mut Session, spot: &Spot) -> Option<Point> {
    if spot.mode == SpotMode::Fill || spot.points.is_empty() {
        return None;
    }
    let id = session.active()?;
    let develop = session.develop_of(id)?.clone();
    let source = session.source_now(id, SourceLevel::Thumb).ok()?;
    let frame = frame_for(&source, &session.source_info(id), &develop, true);
    let (w, h) = frame.fit(PROXY, PROXY);
    if w == 0 || h == 0 {
        return None;
    }
    let (to_px, to_photo) = (frame.norm_to_out(w, h), frame.out_to_norm(w, h));
    let px = |p: Point| {
        let at = to_px.apply(p);
        (at.x as f32, at.y as f32)
    };
    let on_photo = |p: Px| p.0 >= 0.0 && p.1 >= 0.0 && p.0 < w as f32 && p.1 < h as f32;
    let radius = ((spot.size * frame.px_per_long(w)) as f32).max(1.0);
    let around = |p: Px, radii: f32| spots::ring_dirs().map(|(x, y)| plus(p, (x * radius * radii, y * radius * radii)));

    let stroke: Vec<Px> = spot.points.iter().map(|p| px(*p)).collect();
    if let [dab] = stroke[..]
        && around(dab, 1.6).into_iter().all(on_photo)
    {
        return None;
    }
    let probes: Vec<Px> = stroke.iter().step_by(stroke.len().div_ceil(PROBES)).chain(stroke.last()).copied().collect();
    let covered = |p: Px, radii: f32| stroke.iter().any(|q| apart(p, *q) < radii * radius);
    let edge: Vec<Px> = probes.iter().flat_map(|p| around(*p, 1.3)).filter(|p| on_photo(*p) && !covered(*p, 1.2)).collect();
    let has = spot.source_offset.map(|o| {
        let (zero, to) = (px(Point::new(0.0, 0.0)), px(o));
        (to.0 - zero.0, to.1 - zero.1)
    });

    let mut image = frame.sample(&source, w, h);
    negative::apply_in(&mut image, &develop, Some(&frame));
    let unlike = |by: Px| {
        let difference = |p: &Px| {
            let to = plus(*p, by);
            let (a, b) = (image.sample_bilinear(p.0, p.1), image.sample_bilinear(to.0, to.1));
            a.iter().zip(b).map(|(a, b)| (a.max(0.0).sqrt() - b.max(0.0).sqrt()).powi(2)).sum::<f32>()
        };
        edge.iter().map(difference).sum::<f32>()
    };
    let fits = |by: &Px| {
        has.is_none_or(|has| apart(*by, has) > radius)
            && edge.iter().all(|p| on_photo(plus(*p, *by)))
            && probes.iter().all(|p| !covered(plus(*p, *by), 2.0))
    };
    // a wide scribble has room for its source only farther away
    let best = [1.0, 2.0, 4.0, 8.0].into_iter().find_map(|far| {
        let places = spots::candidates(radius * far).into_iter().filter(fits).map(|by| (unlike(by), by));
        places.min_by(|a, b| a.0.total_cmp(&b.0))
    });
    let by = best.filter(|_| !edge.is_empty())?.1;
    let (zero, to) = (to_photo.apply(Point::new(0.0, 0.0)), to_photo.apply(Point::new(f64::from(by.0), f64::from(by.1))));
    Some(Point::new(to.x - zero.x, to.y - zero.y))
}
