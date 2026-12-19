//! An image to measure the cost of handing pixels to Kotlin.

/// RGBA8 pixels, row by row without padding.
#[derive(uniffi::Record)]
pub struct PixelImage {
    pub width: u32,
    pub height: u32,
    pub rgba: Vec<u8>,
}

/// A plain image of the given size.
#[uniffi::export]
pub fn bench_image(width: u32, height: u32) -> PixelImage {
    PixelImage { width, height, rgba: vec![127; width as usize * height as usize * 4] }
}
