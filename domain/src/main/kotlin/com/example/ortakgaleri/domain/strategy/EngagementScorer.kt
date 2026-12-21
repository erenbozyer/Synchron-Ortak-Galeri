package com.example.ortakgaleri.domain.strategy

/** Engagement inputs available for ranking media inside a space. */
data class EngagementMetrics(
    val downloads: Int = 0,
    val reactions: Int = 0,
)

/**
 * Flexible-phase Strategy for ranking media ("most reactions" / "most downloaded").
 * Concrete strategies: [WeightedEngagementScorer] and [MostDownloadedScorer].
 */
fun interface EngagementScorer {
    fun score(metrics: EngagementMetrics): Double
}
