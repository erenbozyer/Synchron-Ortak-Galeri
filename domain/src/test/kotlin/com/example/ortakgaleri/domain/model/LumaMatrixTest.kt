package com.example.ortakgaleri.domain.model

import com.example.ortakgaleri.domain.testing.expectThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LumaMatrixTest {

    @Test
    fun getUsesRowMajorLayout() {
        val matrix = LumaMatrix(3, 2, doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0))

        assertEquals(1.0, matrix[0, 0], 0.0)
        assertEquals(3.0, matrix[2, 0], 0.0)
        assertEquals(4.0, matrix[0, 1], 0.0)
        assertEquals(6.0, matrix[2, 1], 0.0)
    }

    @Test
    fun equalityComparesDimensionsAndDataContent() {
        val a = LumaMatrix(2, 2, doubleArrayOf(1.0, 2.0, 3.0, 4.0))
        val b = LumaMatrix(2, 2, doubleArrayOf(1.0, 2.0, 3.0, 4.0))
        val c = LumaMatrix(2, 2, doubleArrayOf(1.0, 2.0, 3.0, 5.0))

        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertFalse(a == c)
    }

    @Test
    fun uniformAndFromIntsBuildExpectedMatrices() {
        val uniform = LumaMatrix.uniform(2, 2, 7.5)
        assertEquals(7.5, uniform[1, 1], 0.0)
        assertEquals(4, uniform.data.size)

        val fromInts = LumaMatrix.fromInts(2, 1, intArrayOf(10, 20))
        assertEquals(10.0, fromInts[0, 0], 0.0)
        assertEquals(20.0, fromInts[1, 0], 0.0)
    }

    @Test
    fun copyDataReturnsIndependentCopy() {
        val matrix = LumaMatrix(2, 1, doubleArrayOf(1.0, 2.0))
        val copy = matrix.copyData()

        copy[0] = 99.0

        assertEquals(1.0, matrix[0, 0], 0.0)
    }

    @Test
    fun rejectsInvalidDimensionsDataSizeAndIndexes() {
        expectThrows<IllegalArgumentException> { LumaMatrix(0, 2, DoubleArray(0)) }
        expectThrows<IllegalArgumentException> { LumaMatrix(2, 0, DoubleArray(0)) }
        expectThrows<IllegalArgumentException> { LumaMatrix(2, 2, doubleArrayOf(1.0, 2.0, 3.0)) }

        val matrix = LumaMatrix(2, 2, DoubleArray(4))
        expectThrows<IllegalArgumentException> { matrix[2, 0] }
        expectThrows<IllegalArgumentException> { matrix[0, 2] }
        expectThrows<IllegalArgumentException> { matrix[-1, 0] }
        assertTrue(matrix.width == 2 && matrix.height == 2)
    }
}
