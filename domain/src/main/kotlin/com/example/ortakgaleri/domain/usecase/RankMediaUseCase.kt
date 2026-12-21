package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.port.DownloadLedger
import com.example.ortakgaleri.domain.repository.MediaRepository
import com.example.ortakgaleri.domain.repository.ReactionRepository
import com.example.ortakgaleri.domain.strategy.EngagementMetrics
import com.example.ortakgaleri.domain.strategy.EngagementScorer

/** One media item in the ranked "En İyi 10" list (rank is 1-based). */
data class RankedMedia(
    val rank: Int,
    val media: MediaItem,
    val metrics: EngagementMetrics,
    val score: Double,
)

/**
 * Ranks the media of a space for the "En İyi 10" screen (F10).
 *
 * [scorer] is injected as a Strategy ([WeightedEngagementScorer] or
 * [MostDownloadedScorer]). Metrics per media are:
 *  - `downloads`: number of distinct non-blank `memberId`s in [DownloadLedger],
 *    so repeated downloads by the same user count exactly once even if the
 *    ledger stores every download event;
 *  - `reactions`: number of emoji [com.example.ortakgaleri.domain.model.Reaction]s.
 *
 * Ordering is deterministic: score descending, then media id ascending. Ties
 * are not broken by insertion order.
 */
class RankMediaUseCase(
    private val mediaRepository: MediaRepository,
    private val reactionRepository: ReactionRepository,
    private val downloadLedger: DownloadLedger,
    private val scorer: EngagementScorer,
) {

    fun execute(spaceId: String, limit: Int = DEFAULT_LIMIT): List<RankedMedia> {
        require(limit >= 0) { "limit must be >= 0" }
        if (limit == 0) return emptyList()

        val ranked = mediaRepository.findBySpace(spaceId).map { media ->
            val metrics = metricsFor(media)
            RankedMedia(
                rank = 0,
                media = media,
                metrics = metrics,
                score = scorer.score(metrics),
            )
        }.sortedWith(
            compareByDescending<RankedMedia> { it.score }.thenBy { it.media.id },
        )

        return ranked.take(limit).mapIndexed { index, item -> item.copy(rank = index + 1) }
    }

    private fun metricsFor(media: MediaItem): EngagementMetrics {
        val uniqueDownloaders = downloadLedger.findByMedia(media.id)
            .map { it.memberId }
            .filter { it.isNotBlank() }
            .distinct()
            .size
        val reactions = reactionRepository.findByMedia(media.id).size
        return EngagementMetrics(downloads = uniqueDownloaders, reactions = reactions)
    }

    companion object {
        const val DEFAULT_LIMIT: Int = 10
    }
}
