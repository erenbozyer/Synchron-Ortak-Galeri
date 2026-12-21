package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.testing.expectThrows
import org.junit.Assert.assertEquals
import org.junit.Test

class EngagementScorerTest {

    @Test
    fun weightedScorerUsesThreePerDownloadAndOnePerReactionByDefault() {
        val scorer: EngagementScorer = WeightedEngagementScorer()

        assertEquals(11.0, scorer.score(EngagementMetrics(downloads = 2, reactions = 5)), 0.0)
        assertEquals(0.0, scorer.score(EngagementMetrics()), 0.0)
        assertEquals(3.0, scorer.score(EngagementMetrics(downloads = 1, reactions = 0)), 0.0)
        assertEquals(1.0, scorer.score(EngagementMetrics(downloads = 0, reactions = 1)), 0.0)
    }

    @Test
    fun weightedScorerSupportsConfigurableWeights() {
        val scorer = WeightedEngagementScorer(downloadWeight = 0.5, reactionWeight = 2.0)

        assertEquals(0.5 * 4 + 2.0 * 3, scorer.score(EngagementMetrics(4, 3)), 0.0)
    }

    @Test
    fun mostDownloadedScorerCountsOnlyDistinctDownloads() {
        val scorer: EngagementScorer = MostDownloadedScorer()

        assertEquals(4.0, scorer.score(EngagementMetrics(downloads = 4, reactions = 99)), 0.0)
        assertEquals(0.0, scorer.score(EngagementMetrics(downloads = 0, reactions = 12)), 0.0)
    }

    @Test
    fun weightedScorerRejectsNegativeOrNonFiniteWeights() {
        expectThrows<IllegalArgumentException> { WeightedEngagementScorer(downloadWeight = -1.0) }
        expectThrows<IllegalArgumentException> { WeightedEngagementScorer(reactionWeight = -0.1) }
        expectThrows<IllegalArgumentException> {
            WeightedEngagementScorer(downloadWeight = Double.NaN)
        }
        expectThrows<IllegalArgumentException> {
            WeightedEngagementScorer(reactionWeight = Double.POSITIVE_INFINITY)
        }
    }
}
