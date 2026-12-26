//! The app's own presets, next to the engine's: the look of an early pocket digital camera, some of them with its flash.
//!
//! The flash is a mask of the preset, a circle in the middle of the photo as shot. All of them have the same one and
//! differ in how strong it is, so an earlier preset's flash can be told from a mask the user made or moved.

use lightcraft_engine::develop::{DevelopSettings, Mask, MaskOp, MaskShape, Preset};
use serde_json::{Value, json};

/// The app translates it by this name.
const GROUP: &str = "Digital";
const FLASH: &str = "Flash";
/// Parts of the photo's long edge.
const FLASH_RADIUS: f64 = 0.52;
const FLASH_FEATHER: f64 = 100.0;

/// The flash as a preset holds it, with what it does inside the circle.
fn flash(adjust: Value) -> Value {
    json!([{
        "name": FLASH,
        "on_photo": true,
        "components": [{"shape": {
            "kind": "radial",
            "center": {"x": 0.5, "y": 0.5},
            "rx": FLASH_RADIUS,
            "ry": FLASH_RADIUS,
            "angle": 0.0,
            "feather": FLASH_FEATHER,
            "invert": false,
        }}],
        "adjust": adjust,
    }])
}

fn preset(id: &str, name: &str, settings: Value) -> Preset {
    Preset { id: format!("cc.digital.{id}"), name: name.into(), group: GROUP.into(), settings, favorite: false, builtin: true }
}

/// A colour channel's curve. The cold tone is made with these and not with colour grading: the engine scales every
/// number by the amount, the hue of a colour too, so at 200 % blue would come out as another colour.
fn curve(black: f64, middle: f64, white: f64) -> Value {
    json!([{"x": 0.0, "y": black}, {"x": 0.5, "y": middle}, {"x": 1.0, "y": white}])
}

/// Ids are kept in the user's library: never change one.
pub(crate) fn presets() -> Vec<Preset> {
    vec![
        preset(
            "party-flash",
            "Party Flash",
            json!({
                "light": {"exposure": -0.5, "contrast": 36.0, "whites": 34.0, "blacks": -22.0},
                "curve": {"blue": curve(0.03, 0.51, 1.0)},
                "color": {"vibrance": 8.0},
                "vignette": {"amount": -30.0, "midpoint": 35.0},
                "grain": {"amount": 14.0, "size": 20.0, "roughness": 55.0},
                "masks": flash(json!({"exposure": 1.5, "whites": 35.0, "contrast": 10.0})),
            }),
        ),
        preset(
            "night-flash",
            "Night Flash",
            json!({
                "light": {"exposure": -0.9, "contrast": 28.0, "whites": 20.0, "blacks": -18.0},
                "curve": {"red": curve(0.0, 0.46, 0.98), "blue": curve(0.05, 0.53, 1.0)},
                "color": {"saturation": -10.0},
                "vignette": {"amount": -40.0, "midpoint": 30.0},
                "grain": {"amount": 34.0, "size": 25.0, "roughness": 60.0},
                "masks": flash(json!({"exposure": 2.0, "whites": 30.0})),
            }),
        ),
        preset(
            "pocket",
            "Pocket Digital",
            json!({
                "light": {"contrast": 26.0, "highlights": 12.0, "whites": 20.0, "blacks": -14.0},
                "color": {"vibrance": 14.0, "saturation": 12.0},
                "detail": {"sharpen_amount": 95.0, "sharpen_radius": 1.6},
                "vignette": {"amount": -10.0},
            }),
        ),
        preset(
            "cold-sensor",
            "Cold Sensor",
            json!({
                "light": {"contrast": 14.0, "whites": 16.0},
                "curve": {"red": curve(0.0, 0.455, 0.96), "blue": curve(0.03, 0.545, 1.0)},
                "color": {"saturation": -22.0},
                "grain": {"amount": 12.0, "size": 20.0, "roughness": 50.0},
            }),
        ),
        preset(
            "low-light",
            "Low Light",
            json!({
                "light": {"exposure": -0.2, "contrast": -8.0, "whites": 10.0},
                "curve": {"shadows": 28.0, "blue": curve(0.04, 0.51, 0.98)},
                "color": {"saturation": -14.0},
                "vignette": {"amount": -28.0, "midpoint": 40.0},
                "grain": {"amount": 48.0, "size": 32.0, "roughness": 65.0},
                "masks": flash(json!({"exposure": 0.7})),
            }),
        ),
    ]
}

/// Whether the mask is the flash of one of the presets, where it was put. Turning the photo changes only its angle.
fn is_flash(mask: &Mask) -> bool {
    let [part] = mask.components.as_slice() else { return false };
    let MaskShape::Radial { center, rx, ry, feather, invert: false, .. } = part.shape else { return false };
    mask.name == FLASH
        && !mask.invert
        && mask.refine == 0.0
        && !part.invert
        && part.op == MaskOp::Add
        && [center.x, center.y, rx, ry, feather] == [0.5, 0.5, FLASH_RADIUS, FLASH_RADIUS, FLASH_FEATHER]
}

/// The settings without an earlier preset's flash. The next preset goes on them: the engine would leave the same mask
/// at its old strength, or put a second one on top.
pub(crate) fn without_flash(settings: &DevelopSettings) -> DevelopSettings {
    let mut settings = settings.clone();
    settings.masks.retain(|mask| !is_flash(mask));
    settings
}
