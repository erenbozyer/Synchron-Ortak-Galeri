package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.LumaMatrix
import com.example.ortakgaleri.domain.testing.expectThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaplacianBlurCheckTest {

    private fun checkerboard(size: Int = 8): LumaMatrix = LumaMatrix(
        size,
        size,
        DoubleArray(size * size) { index ->
            val x = index % size
            val y = index / size
            if ((x + y) % 2 == 0) 0.0 else 255.0
        },
    )

    private fun linearRamp(size: Int = 8): LumaMatrix = LumaMatrix(
        size,
        size,
        DoubleArray(size * size) { index ->
            val x = index % size
            val y = index / size
            (x * 10 + y * 10).toDouble()
        },
    )

    private fun verticalStep(size: Int = 8): LumaMatrix = LumaMatrix(
        size,
        size,
        DoubleArray(size * size) { index ->
            val x = index % size
            if (x < size / 2) 0.0 else 255.0
        },
    )

    @Test
    fun sharpCheckerboardPassesWithHighVariance() {
        val result = LaplacianBlurCheck().check(checkerboard())

        assertTrue(result.passed)
        assertNull(result.reason)
        // Interior responses are all +/-1020, mean 0, so variance is 1020^2.
        assertEquals(1020.0 * 1020.0, result.score, 1e-9)
    }

    @Test
    fun uniformImageHasZeroVarianceAndFails() {
        val result = LaplacianBlurCheck().check(LumaMatrix.uniform(8, 8, 128.0))

        assertFalse(result.passed)
        assertEquals(0.0, result.score, 0.0)
        assertNotNull(result.reason)
        assertTrue(result.reason!!.contains("blurry"))
    }

    @Test
    fun linearRampHasZeroLaplacianVarianceAndFails() {
        val result = LaplacianBlurCheck().check(linearRamp())

        assertFalse(result.passed)
        assertEquals(0.0, result.score, 0.0)
    }

    @Test
    fun stepEdgeRespondsAtBoundaryAndRespectsConfiguredThreshold() {
        val step = verticalStep()

        val result = LaplacianBlurCheck(minVariance = 10_000.0).check(step)
        assertTrue(result.passed)
        assertNull(result.reason)
        // 12 edge responses of +/-255 among 36 interior pixels, mean 0.
        assertEquals(21_675.0, result.score, 1e-9)

        val strict = LaplacianBlurCheck(minVariance = 30_000.0).check(step)
        assertFalse(strict.passed)
        assertNotNull(strict.reason)
        assertEquals(21_675.0, strict.score, 1e-9)

        // Threshold comparison is inclusive.
        assertTrue(LaplacianBlurCheck(minVariance = 21_675.0).check(step).passed)
    }

    @Test
    fun tinyMatrixHasNoInteriorAndFails() {
        val tiny = LumaMatrix(2, 2, doubleArrayOf(0.0, 255.0, 255.0, 0.0))

        val result = LaplacianBlurCheck().check(tiny)

        assertFalse(result.passed)
        assertEquals(0.0, result.score, 0.0)
        assertEquals(0.0, LaplacianBlurCheck.varianceOfLaplacian(tiny), 0.0)
    }

    @Test
    fun rejectsNegativeOrNonFiniteThreshold() {
        expectThrows<IllegalArgumentException> { LaplacianBlurCheck(minVariance = -1.0) }
        expectThrows<IllegalArgumentException> { LaplacianBlurCheck(minVariance = Double.NaN) }
        expectThrows<IllegalArgumentException> {
            LaplacianBlurCheck(minVariance = Double.POSITIVE_INFINITY)
        }
    }
}
