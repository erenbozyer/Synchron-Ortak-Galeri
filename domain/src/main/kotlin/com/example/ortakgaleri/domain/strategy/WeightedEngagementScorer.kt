package com.example.ortakgaleri.domain.strategy

/**
 * Weighted engagement strategy: each distinct download is worth
 * [downloadWeight] (default 3) and each emoji reaction [reactionWeight]
 * (default 1): `score = downloads * 3 + reactions * 1`.
 */
class WeightedEngagementScorer(
    val downloadWeight: Double = DEFAULT_DOWNLOAD_WEIGHT,
    val reactionWeight: Double = DEFAULT_REACTION_WEIGHT,
) : EngagementScorer {

    init {
        require(downloadWeight >= 0.0 && downloadWeight.isFinite()) {
            "downloadWeight must be finite and >= 0"
        }
        require(reactionWeight >= 0.0 && reactionWeight.isFinite()) {
            "reactionWeight must be finite and >= 0"
        }
    }

    override fun score(metrics: EngagementMetrics): Double =
        metrics.downloads * downloadWeight + metrics.reactions * reactionWeight

    companion object {
        const val DEFAULT_DOWNLOAD_WEIGHT: Double = 3.0
        const val DEFAULT_REACTION_WEIGHT: Double = 1.0
    }
}
