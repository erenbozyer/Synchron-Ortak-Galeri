package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.LumaMatrix
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin perceptual hash (pHash) duplicate strategy (F9).
 *
 * Pipeline, entirely on [LumaMatrix] (no `Bitmap`):
 * 1. bilinearly resample to 32×32,
 * 2. 2-D DCT-II,
 * 3. keep the low 8×8 frequencies, drop DC,
 * 4. compare the 63 AC coefficients against their median to build a 63-bit hash.
 *
 * Two hashes are near-duplicates when their Hamming distance is at most
 * [maxHammingDistance]. [referenceHashes] are hashes of already accepted media;
 * pass them at construction time or through the two-argument [check] overload.
 * With no references the check passes with score `1.0`.
 *
 * [QualityCheckResult.score] is distinctness in `[0, 1]`: `minDistance / 63`.
 * Higher is better; identical images score `0.0`.
 */
class PerceptualHashDuplicateCheck(
    val referenceHashes: Set<Long> = emptySet(),
    val maxHammingDistance: Int = DEFAULT_MAX_HAMMING_DISTANCE,
) : QualityCheck {

    private val references: Set<Long> = referenceHashes.toSet()

    init {
        require(maxHammingDistance in 0..64) { "maxHammingDistance must be in 0..64" }
    }

    override fun check(luma: LumaMatrix): QualityCheckResult = check(luma, references)

    /** Checks [luma] against an explicit collection of existing hashes instead of the constructor set. */
    fun check(luma: LumaMatrix, existingHashes: Collection<Long>): QualityCheckResult {
        if (existingHashes.isEmpty()) {
            return QualityCheckResult(passed = true, score = 1.0)
        }
        val hash = hash(luma)
        var minDistance = BITS
        for (existing in existingHashes) {
            val distance = hammingDistance(hash, existing)
            if (distance < minDistance) minDistance = distance
        }
        val distinctness = minDistance / BITS.toDouble()
        return if (minDistance <= maxHammingDistance) {
            QualityCheckResult(
                passed = false,
                score = distinctness,
                reason = "Near-duplicate image (hamming distance $minDistance <= $maxHammingDistance)",
            )
        } else {
            QualityCheckResult(passed = true, score = distinctness)
        }
    }

    /** Computes the 63-bit pHash of [luma]. */
    fun hash(luma: LumaMatrix): Long = computeHash(luma)

    /** Hamming distance between two 64-bit hashes (both `Long` values). */
    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    companion object {
        /** Max differing bits still considered the same image. */
        const val DEFAULT_MAX_HAMMING_DISTANCE: Int = 8

        private const val TARGET = 32
        private const val LOW = 8
        private const val BITS = LOW * LOW - 1 // 63 AC coefficients

        private val COS: Array<Array<Double>> = Array(LOW) { frequency ->
            DoubleArray(TARGET) { sample ->
                cos((2.0 * sample + 1.0) * frequency * PI / (2.0 * TARGET))
            }
        }

        private val ALPHA: DoubleArray = DoubleArray(LOW) { k ->
            if (k == 0) 1.0 / sqrt(2.0) else 1.0
        }

        /** Stateless computation shared by the instance [hash] method. */
        fun computeHash(luma: LumaMatrix): Long {
            val pixels = resample(luma)

            // Separable DCT-II: first along x (rows -> low u frequencies).
            val temp = Array(TARGET) { DoubleArray(LOW) }
            for (y in 0 until TARGET) {
                val rowOffset = y * TARGET
                for (u in 0 until LOW) {
                    var sum = 0.0
                    val cosU = COS[u]
                    for (x in 0 until TARGET) {
                        sum += pixels[rowOffset + x] * cosU[x]
                    }
                    temp[y][u] = sum * ALPHA[u]
                }
            }

            // Then along y (columns -> low v frequencies), keep 8x8 minus DC.
            val coefficients = DoubleArray(BITS)
            var index = 0
            for (v in 0 until LOW) {
                val cosV = COS[v]
                for (u in 0 until LOW) {
                    if (v == 0 && u == 0) continue
                    var sum = 0.0
                    for (y in 0 until TARGET) {
                        sum += temp[y][u] * cosV[y]
                    }
                    coefficients[index++] = sum * ALPHA[v]
                }
            }

            val sorted = coefficients.copyOf().also { it.sort() }
            val median = sorted[sorted.size / 2]
            var hash = 0L
            for (bit in 0 until BITS) {
                if (coefficients[bit] > median) {
                    hash = hash or (1L shl bit)
                }
            }
            return hash
        }

        private fun resample(luma: LumaMatrix): DoubleArray {
            val width = luma.width
            val height = luma.height
            if (width == TARGET && height == TARGET) return luma.copyData()

            val out = DoubleArray(TARGET * TARGET)
            for (ty in 0 until TARGET) {
                val sourceY = ((ty + 0.5) * height / TARGET - 0.5)
                    .coerceIn(0.0, (height - 1).toDouble())
                val y0 = floor(sourceY).toInt()
                val y1 = min(y0 + 1, height - 1)
                val fy = sourceY - y0
                for (tx in 0 until TARGET) {
                    val sourceX = ((tx + 0.5) * width / TARGET - 0.5)
                        .coerceIn(0.0, (width - 1).toDouble())
                    val x0 = floor(sourceX).toInt()
                    val x1 = min(x0 + 1, width - 1)
                    val fx = sourceX - x0

                    val top = luma[x0, y0] * (1.0 - fx) + luma[x1, y0] * fx
                    val bottom = luma[x0, y1] * (1.0 - fx) + luma[x1, y1] * fx
                    out[ty * TARGET + tx] = top * (1.0 - fy) + bottom * fy
                }
            }
            return out
        }
    }
}
