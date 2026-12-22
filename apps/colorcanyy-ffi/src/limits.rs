//! Memory and disk cache bounds for the mobile bridge.

/// Disk budget for the library's thumbnail cache (in MiB).
pub(crate) const DISK_CACHE_MB: u32 = 512;

/// Upper bound on the engine's memory budget (1.5 GiB).
const MAX_MEMORY_BUDGET: u64 = 3 << 29;

/// A quarter of the device's RAM, capped at 1.5 GiB.
pub(crate) fn memory_budget(device_ram_bytes: u64) -> usize {
    let bytes = (device_ram_bytes / 4).min(MAX_MEMORY_BUDGET);
    usize::try_from(bytes).unwrap_or(usize::MAX)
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
}
