package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.LumaMatrix
import com.example.ortakgaleri.domain.testing.expectThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerceptualHashDuplicateCheckTest {

    private fun pattern(offset: Double = 0.0, inverted: Boolean = false): LumaMatrix {
        val size = 32
        val data = DoubleArray(size * size) { index ->
            val x = index % size
            val y = index / size
            val base = ((x * 37 + y * 91 + (x xor y) * 13) % 256).toDouble()
            val value = if (inverted) 255.0 - base else base
            value + offset
        }
        return LumaMatrix(size, size, data)
    }

    @Test
    fun identicalImageMatchesReferenceHashAsDuplicate() {
        val matrix = pattern()
        val hash = PerceptualHashDuplicateCheck.computeHash(matrix)
        val check = PerceptualHashDuplicateCheck(referenceHashes = setOf(hash))

        val result = check.check(matrix)

        assertFalse(result.passed)
        assertEquals(0.0, result.score, 0.0)
        assertNotNull(result.reason)
        assertTrue(result.reason!!.contains("Near-duplicate"))
    }

    @Test
    fun emptyReferenceSetAcceptsImageAsFirstUpload() {
        val result = PerceptualHashDuplicateCheck().check(pattern())

        assertTrue(result.passed)
        assertEquals(1.0, result.score, 0.0)
        assertNull(result.reason)
    }

    @Test
    fun brightnessOffsetPreservesPerceptualHash() {
        val check = PerceptualHashDuplicateCheck()
        val base = pattern()
        val brighter = pattern(offset = 40.0)

        assertEquals(0, check.hammingDistance(check.hash(base), check.hash(brighter)))
        assertFalse(
            PerceptualHashDuplicateCheck(referenceHashes = setOf(check.hash(base))).check(brighter).passed,
        )
    }

    @Test
    fun invertedImageHasLargeHammingDistanceAndPassesAgainstInvertedReference() {
        val check = PerceptualHashDuplicateCheck()
        val base = pattern()
        val inverted = pattern(inverted = true)
        val distance = check.hammingDistance(check.hash(base), check.hash(inverted))

        assertTrue("Expected a large distance, got $distance", distance > check.maxHammingDistance)
        assertTrue(distance > 50)

        val result = check.check(base, listOf(check.hash(inverted)))
        assertTrue(result.passed)
        assertNull(result.reason)
        assertEquals(distance / 63.0, result.score, 0.0)
    }

    @Test
    fun hashIsDeterministicAndSupportsNon32Dimensions() {
        val small = LumaMatrix.fromInts(
            width = 16,
            height = 16,
            data = IntArray(16 * 16) { index ->
                val x = index % 16
                val y = index / 16
                (x * 11 + y * 17 + (x xor y) * 7) % 256
            },
        )

        val first = PerceptualHashDuplicateCheck.computeHash(small)
        val second = PerceptualHashDuplicateCheck.computeHash(small)

        assertEquals(first, second)
    }

    @Test
    fun hammingDistanceCountsDifferingBits() {
        val check = PerceptualHashDuplicateCheck()

        assertEquals(0, check.hammingDistance(0b1010L, 0b1010L))
        assertEquals(4, check.hammingDistance(0b1010L, 0b0101L))
    }

    @Test
    fun rejectsInvalidMaxHammingDistance() {
        expectThrows<IllegalArgumentException> {
            PerceptualHashDuplicateCheck(maxHammingDistance = -1)
        }
        expectThrows<IllegalArgumentException> {
            PerceptualHashDuplicateCheck(maxHammingDistance = 65)
        }
    }
}
