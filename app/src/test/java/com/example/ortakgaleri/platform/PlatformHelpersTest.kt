package com.example.ortakgaleri.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Android'e dokunmayan saf yardımcıların JVM testleri.
 * (MediaStore/Exif/Bitmap adaptörlerinin gerçek davranışı cihazda doğrulanmalıdır.)
 */
class PlatformHelpersTest {

    @Test
    fun bitmapSampler_calculateInSampleSize_powerOfTwoNotBelowTarget() {
        assertEquals(1, BitmapImageSampler.calculateInSampleSize(512, 512, 512))
        assertEquals(2, BitmapImageSampler.calculateInSampleSize(1024, 1024, 512))
        assertEquals(2, BitmapImageSampler.calculateInSampleSize(2048, 1024, 512))
        assertEquals(1, BitmapImageSampler.calculateInSampleSize(32, 32, 32))
        assertEquals(1, BitmapImageSampler.calculateInSampleSize(0, 32, 32))
    }

    @Test
    fun bitmapSampler_lumaFromArgb_usesBt601Weights() {
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val red = 0xFFFF0000.toInt()
        val green = 0xFF00FF00.toInt()
        val blue = 0xFF0000FF.toInt()
        val luma = BitmapImageSampler.lumaFromArgb(intArrayOf(white, black, red, green, blue))
        assertEquals(255.0, luma[0], 0.001)
        assertEquals(0.0, luma[1], 0.001)
        assertEquals(0.299 * 255.0, luma[2], 0.001)
        assertEquals(0.587 * 255.0, luma[3], 0.001)
        assertEquals(0.114 * 255.0, luma[4], 0.001)
    }

    @Test
    fun commandWorker_shouldRetry_respectsAttemptCap() {
        assertTrue(CommandWorker.shouldRetry(failedAttempts = 1, maxAttempts = 3))
        assertTrue(CommandWorker.shouldRetry(failedAttempts = 2, maxAttempts = 3))
        assertFalse(CommandWorker.shouldRetry(failedAttempts = 3, maxAttempts = 3))
        assertFalse(CommandWorker.shouldRetry(failedAttempts = 1, maxAttempts = 1))
    }

    @Test
    fun workManagerScheduler_uniqueNameIsPerCommand() {
        assertEquals(
            "ortakgaleri-command-cmd-1",
            WorkManagerScheduler.uniqueWorkName("cmd-1"),
        )
    }
}
