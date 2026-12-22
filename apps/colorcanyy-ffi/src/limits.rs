//! Memory and disk cache bounds for the mobile bridge.

/// Disk budget for the library's thumbnail cache (in MiB).
pub(crate) const DISK_CACHE_MB: u32 = 512;

// shortcut: provisional preview-edge cap until measured on a phone.
pub(crate) const MAX_PREVIEW_EDGE: u32 = 4096;

// shortcut: a quarter of the RAM and the engine's own per-pixel figures (export/prepare.rs, render_weight), without the
// copies retouch spots add; provisional until measured on a phone.
pub(crate) fn export_fits(device_ram_bytes: u64, source_pixels: u64, output_pixels: u64) -> bool {
    source_pixels.saturating_mul(12).saturating_add(output_pixels.saturating_mul(36)) <= device_ram_bytes / 4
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
