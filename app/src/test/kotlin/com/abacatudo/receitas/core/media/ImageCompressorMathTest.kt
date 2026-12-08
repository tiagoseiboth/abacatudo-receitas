package com.abacatudo.receitas.core.media

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageCompressorMathTest {

    @Test
    fun `computeSampleSize returns power of two downsampling factor`() {
        assertEquals(2, ImageCompressor.computeSampleSize(4000, 3000, 1280))
        assertEquals(1, ImageCompressor.computeSampleSize(800, 600, 1280))
        assertEquals(1, ImageCompressor.computeSampleSize(0, 0, 1280))
    }

    @Test
    fun `computeTargetDimensions preserves aspect ratio without upscaling`() {
        assertEquals(1280 to 640, ImageCompressor.computeTargetDimensions(2560, 1280, 1280))
        assertEquals(640 to 1280, ImageCompressor.computeTargetDimensions(1000, 2000, 1280))
        assertEquals(800 to 600, ImageCompressor.computeTargetDimensions(800, 600, 1280))
    }
}
