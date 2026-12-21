package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.LumaMatrix

/** Result of a flexible-phase quality check. */
data class QualityCheckResult(
    val passed: Boolean,
    val score: Double,
    val reason: String? = null,
)

/**
 * Flexible-phase Strategy for pre-upload quality filters (duplicate / blur).
 * Concrete pure-Kotlin checks: [PerceptualHashDuplicateCheck] and [LaplacianBlurCheck].
 */
fun interface QualityCheck {
    fun check(luma: LumaMatrix): QualityCheckResult
}
