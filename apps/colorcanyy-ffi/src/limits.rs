//! Memory and disk cache bounds for the mobile bridge.

use lightcraft_engine::develop::{DevelopSettings, Light};

/// Disk budget for the library's thumbnail cache (in MiB).
pub(crate) const DISK_CACHE_MB: u32 = 512;

// shortcut: provisional preview-edge cap until measured on a phone.
pub(crate) const MAX_PREVIEW_EDGE: u32 = 4096;

/// The most memory an export holds at once: while the photo is decoded, or while it is developed and encoded.
///
/// Measured as the peak of the heap for 6 to 50 MP photos of every kind that can be imported. Below a long edge of 1280
/// the engine shrinks the photo while decoding it, which can need more than this, but showing the photo needed as much.
pub(crate) fn export_bytes(source_pixels: u64, output_pixels: u64, settings: &DevelopSettings) -> u64 {
    // three floats a pixel, twice: a photo taken with the phone upright is turned into a second copy
    let decoding = source_pixels.saturating_mul(24);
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

// shortcut: a quarter of the RAM, until `MemoryBenchmark` shows on a 4 GB phone that more is safe.
pub(crate) fn export_fits(device_ram_bytes: u64, export_bytes: u64) -> bool {
    export_bytes <= device_ram_bytes / 4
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

// shortcut: provisional pixel-count cap (12 bytes per pixel within a fifth of RAM, at most 150 MP) until measured on a phone.
pub(crate) fn max_pixels(device_ram_bytes: u64) -> u64 {
    (device_ram_bytes / 60).min(MAX_PIXELS)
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
        for (measured, source, output, edits) in [
            (910, 24 * MP, 24 * MP, &[][..]),
            (910, 24 * MP, 24 * MP, light),
            (585, 24 * MP, 4096 * 2731, &[]),
            (537, 24 * MP, 2048 * 1365, &[]),
            (537, 24 * MP, 2048 * 1365, detail),
            (1141, 8192 * 6144, 2048 * 1536, &[]),
            (1399, 24 * MP, 24 * MP, &[("light.shadows", 50.0)]),
            (1820, 24 * MP, 24 * MP, detail),
        ] {
            let estimate = export_bytes(source, output, &edited(edits)) >> 20;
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
                assert!(max_pixels(lo) <= max_pixels(hi));
            }
        }
        assert!(max_file_bytes(2 << 30) < max_file_bytes(4 << 30));
        assert!(max_pixels(2 << 30) < max_pixels(4 << 30));
        assert_eq!(max_file_bytes(32 << 30), max_file_bytes(u64::MAX));
        assert_eq!(max_pixels(32 << 30), max_pixels(u64::MAX));
    }
}
