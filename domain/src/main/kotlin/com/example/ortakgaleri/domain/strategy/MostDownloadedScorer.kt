package com.example.ortakgaleri.domain.strategy

/**
 * Second engagement strategy ("en çok indirilen"): score is just the number of
 * distinct downloaders; reactions are ignored.
 */
class MostDownloadedScorer : EngagementScorer {
    override fun score(metrics: EngagementMetrics): Double = metrics.downloads.toDouble()
}
