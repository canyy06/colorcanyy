//! Memory and disk cache bounds for the mobile bridge.

use craft_image_codecs::{jpeg_inks, png_probe, tiff_probe};
use lightcraft_codecs::Format;
use lightcraft_engine::develop::{DevelopSettings, Light};

// shortcut: provisional limits on a preset file until one that people use is larger. A file with more presets than
// anyone would look through could not be taken back: they are deleted one by one.
pub(crate) const MAX_PRESET_BYTES: u64 = 4 << 20;
pub(crate) const MAX_PRESETS_PER_FILE: usize = 1000;

// shortcut: provisional, like the above. The engine draws any number of spots, parts of masks and brush strokes, one by
// one. With the worst presets below this a thumbnail took a computer 6 to 16 seconds; 4 MiB hold over 40 000 spots.
// A raw photo edited in another program is held to it too, but the points painted in its masks count apart, see below.
pub(crate) const MAX_PRESET_PIECES: usize = 200;

// shortcut: provisional until real edited photos and a slow phone are measured. Every preview draws them all again: on a
// Galaxy S24 FE (24 MP, brush size 0.03) this many take 4.5 seconds, as long as 200 small spots. On its four slow
// cores alone half as many take 19 seconds, so there is no room for more. Wider brushes take longer.
pub(crate) const MAX_PHOTO_MASK_POINTS: usize = 20_000;

/// Disk budget for the library's thumbnail cache (in MiB).
pub(crate) const DISK_CACHE_MB: u32 = 512;

// shortcut: provisional preview-edge cap until measured on a phone.
pub(crate) const MAX_PREVIEW_EDGE: u32 = 4096;

/// The longest side a WebP file can have.
pub(crate) const MAX_WEBP_EDGE: usize = 16_384;

/// The most memory an export holds at once: while the photo is decoded, or while it is developed and encoded.
///
/// Measured as the peak of the heap for 6 to 50 MP photos of every kind that can be imported. Below a long edge of 1280
/// the engine shrinks the photo while decoding it, which can need more than this, but showing the photo needed as much.
pub(crate) fn export_bytes(source_pixels: u64, output_pixels: u64, settings: &DevelopSettings, is_raw: bool) -> u64 {
    // three floats a pixel, twice: a photo taken with the phone upright is turned into a second copy.
    // A raw photo's sensor data comes on top; other formats that need more were held to `max_pixels` when they were added.
    let decoding = source_pixels.saturating_mul(if is_raw { 29 } else { 24 });
    decoding.max(source_pixels.saturating_mul(12).saturating_add(output_pixels.saturating_mul(bytes_per_output_pixel(settings))))
}

/// What the edits make the engine hold for each pixel it writes. Anything not measured to be cheap counts as the dearest.
pub(crate) fn bytes_per_output_pixel(settings: &DevelopSettings) -> u64 {
    let mut s = settings.clone();
    let none = DevelopSettings::default();
    s.wb = none.wb;
    s.curve = none.curve.clone();
    s.color = none.color;
    s.mixer = none.mixer;
    s.treatment = none.treatment;
    s.bw_mix = none.bw_mix;
    s.grading = none.grading;
    s.calibration = none.calibration;
    s.vignette = none.vignette;
    s.grain = none.grain;
    s.geometry = none.geometry.clone();
    // a straightened photo that is also turned is drawn twice
    if s.crop.geometry.angle == none.crop.geometry.angle {
        s.orientation = none.orientation;
    }
    s.crop = none.crop;
    s.light = Light { highlights: s.light.highlights, shadows: s.light.shadows, ..none.light };
    if s == none {
        return 30;
    }
    s.light = none.light;
    if s == none { 50 } else { 82 }
}

// shortcut: close to what exports were seen to take on emulators without failing (550 MB of 2 GB, 1203 MB of 4 GB), and
// enough for 24 MP on 4 GB; to be confirmed or lowered once `MemoryBenchmark` has run on a phone with little RAM.
pub(crate) fn export_fits(device_ram_bytes: u64, export_bytes: u64) -> bool {
    export_bytes <= device_ram_bytes / 10 * 3
}

/// Upper bound on the engine's memory budget (1.5 GiB).
const MAX_MEMORY_BUDGET: u64 = 3 << 29;

/// Upper bound on an imported file's size (512 MiB).
const MAX_FILE_BYTES: u64 = 512 << 20;

/// Upper bound on an imported photo's pixel count.
const MAX_PIXELS: u64 = 150_000_000;

/// A quarter of the device's RAM, capped at 1.5 GiB.
pub(crate) fn memory_budget(device_ram_bytes: u64) -> usize {
    let bytes = (device_ram_bytes / 4).min(MAX_MEMORY_BUDGET);
    usize::try_from(bytes).unwrap_or(usize::MAX)
}

// shortcut: provisional file-size cap (RAM / 16, at most 512 MiB) until measured on a phone.
pub(crate) fn max_file_bytes(device_ram_bytes: u64) -> u64 {
    (device_ram_bytes / 16).min(MAX_FILE_BYTES)
}

// shortcut: provisional pixel-count cap (a fifth of RAM, at most 150 MP) until measured on a phone.
pub(crate) fn max_pixels(device_ram_bytes: u64, bytes_per_pixel: u64) -> u64 {
    (device_ram_bytes / 5 / bytes_per_pixel.max(1)).min(MAX_PIXELS)
}

/// The most memory a file takes for each of its pixels while it is opened small, measured like [`export_bytes`]. Only
/// JPEG and raw photos shrink on the way; the others are decoded whole first.
pub(crate) fn opening_bytes_per_pixel(bytes: &[u8]) -> u64 {
    if lightcraft_raw::probe(bytes).is_some() {
        return 12;
    }
    match lightcraft_codecs::sniff(bytes) {
        // four inks are converted at full size
        Some(Format::Jpeg) => {
            if jpeg_inks::jpeg_components(bytes) == Some(4) {
                33
            } else {
                12
            }
        }
        Some(Format::Png) => {
            if png_probe::pixel_model(bytes).is_ok_and(|m| m.bit_depth < 16) {
                21
            } else {
                37
            }
        }
        Some(Format::WebP | Format::Gif | Format::Bmp) => 21,
        Some(Format::Tiff) => {
            if tiff_probe::decode_info(bytes, u64::MAX).is_ok_and(|i| i.bit_depth <= 8) {
                33
            } else {
                49
            }
        }
        Some(Format::Avif) => 47,
        _ => 69,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use lightcraft_engine::develop::controls;

    fn edited(edits: &[(&str, f64)]) -> DevelopSettings {
        let mut s = DevelopSettings::default();
        for (control, value) in edits {
            assert!(controls::set(&mut s, control, *value), "{control}");
        }
        s
    }

    /// The peaks measured with a counting allocator on 2026-12-24 (MiB): never estimated lower, and not much higher.
    #[test]
    fn the_estimate_covers_what_exports_were_measured_to_need() {
        const MP: u64 = 1_000_000;
        let detail: &[(&str, f64)] = &[("detail.sharpenAmount", 80.0), ("detail.nrLuminance", 50.0), ("detail.nrColor", 50.0)];
        let light: &[(&str, f64)] = &[("light.exposure", 1.0), ("wb.temp", 4000.0), ("color.vibrance", 40.0), ("grading.midtones.sat", 30.0)];
        for (measured, source, output, edits, is_raw) in [
            (910, 24 * MP, 24 * MP, &[][..], false),
            (910, 24 * MP, 24 * MP, light, false),
            (585, 24 * MP, 4096 * 2731, &[], false),
            (537, 24 * MP, 2048 * 1365, &[], false),
            (537, 24 * MP, 2048 * 1365, detail, false),
            (1141, 8192 * 6144, 2048 * 1536, &[], false),
            (1399, 24 * MP, 24 * MP, &[("light.shadows", 50.0)], false),
            (1820, 24 * MP, 24 * MP, detail, false),
            (573, 24 * MP, 2048 * 1365, detail, true),
            (652, 24 * MP, 3000 * 2000, detail, true),
        ] {
            let estimate = export_bytes(source, output, &edited(edits), is_raw) >> 20;
            assert!((measured..measured + measured / 5).contains(&estimate), "{measured} measured, {estimate} estimated: {edits:?}");
        }
    }

    #[test]
    fn an_edit_that_was_not_measured_counts_as_the_dearest() {
        assert_eq!(bytes_per_output_pixel(&edited(&[])), 30);
        assert_eq!(bytes_per_output_pixel(&edited(&[("light.highlights", -1.0), ("light.whites", 5.0)])), 50);
        for control in ["effects.clarity", "effects.dehaze", "detail.nrColor", "optics.defringePurple", "lensBlur.amount", "enhance.denoise"] {
            assert_eq!(bytes_per_output_pixel(&edited(&[(control, 1.0)])), 82, "{control}");
        }
        let mut turned = DevelopSettings { orientation: lightcraft_raw::Orientation::Rotate90, ..Default::default() };
        assert_eq!(bytes_per_output_pixel(&turned), 30);
        turned.crop.geometry.angle = 3.0;
        assert_eq!(bytes_per_output_pixel(&turned), 82);
    }

    #[test]
    fn formats_count_for_what_opening_them_was_measured_to_need() {
        use lightcraft_codecs::{ChromaSubsampling, EncodeImage, EncodeMeta, Samples, TiffCompression, encode};
        let (small, deep, none) = ([9u8; 48], [9u16; 48], EncodeMeta::default());
        let small = EncodeImage::new(4, 4, 3, Samples::U8(&small));
        let deep = EncodeImage::new(4, 4, 3, Samples::U16(&deep));
        for (bytes, expected) in [
            (encode::encode_jpeg(&small, 90, ChromaSubsampling::S420, &none), 12),
            (encode::encode_png(&small, &none), 21),
            (encode::encode_png(&deep, &none), 37),
            (encode::encode_webp_lossless(&small, &none), 21),
            (encode::encode_tiff(&small, TiffCompression::None, &none), 33),
            (encode::encode_tiff(&deep, TiffCompression::None, &none), 49),
        ] {
            assert_eq!(opening_bytes_per_pixel(&bytes.unwrap()), expected);
        }
        assert_eq!(opening_bytes_per_pixel(b"nothing known"), 69);
    }

    /// The goal of the limit: what phones of 4 GB report (3.6 GB and up) is enough for 24 MP, but not for the dearest edits.
    #[test]
    fn a_phone_with_4_gb_exports_24_mp_at_full_size() {
        let fits = |ram, edits| export_fits(ram, export_bytes(24_000_000, 24_000_000, &edited(edits), false));
        assert!(fits(3_600_000_000, &[("light.exposure", 1.0)]));
        assert!(!fits(4 << 30, &[("detail.nrColor", 50.0)]));
        assert!(!fits(2 << 30, &[]));
    }

    #[test]
    fn memory_budget_scales_with_ram_and_caps_at_high_ram() {
        let sizes: [u64; 7] = [0, 512 << 20, 2 << 30, 4 << 30, 8 << 30, 32 << 30, u64::MAX];
        for pair in sizes.windows(2) {
            if let [lo, hi] = *pair {
                assert!(memory_budget(lo) <= memory_budget(hi));
            }
        }
        assert!(memory_budget(2 << 30) < memory_budget(4 << 30));
        for ram in sizes.into_iter().skip(1) {
            assert!((memory_budget(ram) as u64) < ram);
        }
        assert_eq!(memory_budget(32 << 30), memory_budget(u64::MAX));
    }

    #[test]
    fn import_limits_scale_with_ram_and_cap_at_high_ram() {
        let sizes: [u64; 7] = [0, 256 << 20, 2 << 30, 4 << 30, 8 << 30, 32 << 30, u64::MAX];
        for pair in sizes.windows(2) {
            if let [lo, hi] = *pair {
                assert!(max_file_bytes(lo) <= max_file_bytes(hi));
                assert!(max_pixels(lo, 12) <= max_pixels(hi, 12));
            }
        }
        assert!(max_file_bytes(2 << 30) < max_file_bytes(4 << 30));
        assert!(max_pixels(2 << 30, 12) < max_pixels(4 << 30, 12));
        assert!(max_pixels(4 << 30, 69) < max_pixels(4 << 30, 12));
        assert_eq!(max_file_bytes(32 << 30), max_file_bytes(u64::MAX));
        assert_eq!(max_pixels(32 << 30, 12), max_pixels(u64::MAX, 12));
    }
}
