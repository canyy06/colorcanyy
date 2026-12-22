# ColorCanyy: Photo Editor

**A free, privacy-first photo editor for Android. In development.**

ColorCanyy brings a desktop-class, non-destructive RAW and JPEG editing engine to Android phones. It is built on [LightCraft](https://github.com/storytold/lightcraft), an open-source photo editor written in Rust, with a native Kotlin and Jetpack Compose interface designed for touch.

> **Status:** Phase 1 (project skeleton and Rust–Kotlin bridge) is complete; Phase 2 (open, view and export photos) is next. Not released yet.

## Planned for v1
- 41 built-in presets with adjustable strength, custom presets and XMP preset import
- Crop, rotate, straighten and aspect ratios
- Light, color, effects and detail controls: exposure, tone curve, HSL mixer, color grading, clarity, dehaze, sharpening, noise reduction
- Brush, linear and radial masks; spot removal, healing and red-eye correction
- Library with albums and favorites
- JPEG, PNG and WebP export, with location data removed by default
- No internet permission, no ads, no account, no tracking: photos never leave the phone

## Architecture
Kotlin + Jetpack Compose (UI) → UniFFI bridge → LightCraft engine (Rust, built for Android with the NDK)

## Team
| Name | Role |
|---|---|
| Mert Can Yıldırım ([@canyy06](https://github.com/canyy06)) | Android UI (Kotlin, Jetpack Compose) and interface design |
| Enes Küçükşahin ([@enes2q](https://github.com/enes2q)) | Rust engine integration and UniFFI bridge |

## Documentation
- [COLORCANYY.md](https://github.com/canyy06/colorcanyy/blob/android/COLORCANYY.md): project guide (architecture, phases, licensing and security rules)
- [docs/android.md](https://github.com/canyy06/colorcanyy/blob/android/docs/android.md): analysis, decisions and current status

## License and credits
ColorCanyy is based on LightCraft by the ArtCraft team and the LightCraft contributors, and is licensed under MIT OR Apache-2.0 ([LICENSE-MIT](https://github.com/canyy06/colorcanyy/blob/android/LICENSE-MIT), [LICENSE-APACHE](https://github.com/canyy06/colorcanyy/blob/android/LICENSE-APACHE), [NOTICE](https://github.com/canyy06/colorcanyy/blob/android/NOTICE)). ColorCanyy is an independent project, not affiliated with or endorsed by the ArtCraft team.

The original LightCraft README is [here](https://github.com/canyy06/colorcanyy/blob/android/README.md).
