package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.LumaMatrix

/**
 * Pure-Kotlin blur strategy: variance of the 4-neighbour Laplacian (F9).
 *
 * Sharp images produce strong, varying Laplacian responses; blurred/uniform/
 * linear-ramp images produce near-zero variance. The check passes when the
 * variance is at least [minVariance]. Values are expected on the sampler's
 * 0..255 luma scale, so the default threshold is [DEFAULT_MIN_VARIANCE].
 *
 * [QualityCheckResult.score] is the raw Laplacian variance (higher = sharper).
 * No `Bitmap` or Android type enters the domain.
 */
class LaplacianBlurCheck(
    val minVariance: Double = DEFAULT_MIN_VARIANCE,
) : QualityCheck {

    init {
        require(minVariance >= 0.0 && minVariance.isFinite()) {
            "minVariance must be finite and >= 0"
        }
    }

    override fun check(luma: LumaMatrix): QualityCheckResult {
        val variance = varianceOfLaplacian(luma)
        val passed = variance >= minVariance
        return QualityCheckResult(
            passed = passed,
            score = variance,
            reason = if (passed) {
                null
            } else {
                "Image is too blurry (laplacian variance $variance < $minVariance)"
            },
        )
    }

    companion object {
        /** Starting threshold for 0..255 luma images. */
        const val DEFAULT_MIN_VARIANCE: Double = 100.0

        /**
         * Population variance of `4*center - up - down - left - right` over
         * interior pixels. Returns `0.0` when the matrix has no interior
         * (width < 3 or height < 3), so such images fail a positive threshold.
         */
        fun varianceOfLaplacian(luma: LumaMatrix): Double {
            val width = luma.width
            val height = luma.height
            if (width < 3 || height < 3) return 0.0

            val count = (width - 2) * (height - 2)
            val responses = DoubleArray(count)
            var index = 0
            var sum = 0.0
            for (y in 1 until height - 1) {
                for (x in 1 until width - 1) {
                    val laplacian = 4.0 * luma[x, y] -
                        luma[x, y - 1] -
                        luma[x, y + 1] -
                        luma[x - 1, y] -
                        luma[x + 1, y]
                    responses[index++] = laplacian
                    sum += laplacian
                }
            }
            val mean = sum / count
            var squared = 0.0
            for (response in responses) {
                val delta = response - mean
                squared += delta * delta
            }
            return squared / count
        }
    }
}
