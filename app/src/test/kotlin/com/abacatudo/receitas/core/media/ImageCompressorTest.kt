package com.abacatudo.receitas.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageCompressorTest {

    @Test
    fun `selectCompressedBytes enforces 300 KB cap by stepping down quality and dimensions`() {
        val attempts = mutableListOf<Triple<Int, Int, Int>>()
        val result = ImageCompressor.selectCompressedBytes(
            initialWidth = 2160,
            initialHeight = 1440,
            maxDimensionPx = ImageCompressor.CHECKIN_MAX_DIMENSION_PX,
            maxBytes = ImageCompressor.CHECKIN_MAX_OUTPUT_BYTES,
        ) { w, h, quality ->
            attempts += Triple(w, h, quality)
            val simulatedSize = if (w <= 840 && quality <= 65) 280_000 else 360_000
            ByteArray(simulatedSize)
        }

        assertNotNull(result)
        val (bytes, w, h) = result!!
        assertTrue(bytes.size <= ImageCompressor.CHECKIN_MAX_OUTPUT_BYTES)
        assertEquals(840, w)
        assertEquals(560, h)
        assertTrue(attempts.size > 1)
    }

    @Test
    fun `selectCompressedBytes returns null when all fallbacks still exceed maxBytes`() {
        val result = ImageCompressor.selectCompressedBytes(
            initialWidth = 1080,
            initialHeight = 1080,
            maxDimensionPx = ImageCompressor.CHECKIN_MAX_DIMENSION_PX,
            maxBytes = 100_000,
        ) { _, _, _ -> ByteArray(150_000) }

        assertNull(result)
    }

    @Test
    fun `parseExifDateToIso normalizes standard EXIF timestamps and ignores malformed strings`() {
        assertEquals("2026-12-08T19:45:10", ImageCompressor.parseExifDateToIso("2026:12:08 19:45:10"))
        assertEquals("2026-12-09T07:30:00", ImageCompressor.parseExifDateToIso("2026-12-09T07:30:00Z"))
        assertNull(ImageCompressor.parseExifDateToIso(""))
        assertNull(ImageCompressor.parseExifDateToIso("1999:01:01 00:00:00"))
        assertNull(ImageCompressor.parseExifDateToIso("not-a-date"))
    }
}
