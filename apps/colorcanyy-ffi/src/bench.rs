//! An image to measure the cost of handing pixels to Kotlin.

use crate::PixelImage;

/// A plain image of the given size.
#[uniffi::export]
pub fn bench_image(width: u32, height: u32) -> PixelImage {
    PixelImage { width, height, rgba: vec![127; width as usize * height as usize * 4] }
}
