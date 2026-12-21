package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.model.Reaction
import com.example.ortakgaleri.domain.model.ReactionType
import com.example.ortakgaleri.domain.port.DownloadRecord
import com.example.ortakgaleri.domain.strategy.EngagementScorer
import com.example.ortakgaleri.domain.strategy.MostDownloadedScorer
import com.example.ortakgaleri.domain.strategy.WeightedEngagementScorer
import com.example.ortakgaleri.domain.testing.FakeDownloadLedger
import com.example.ortakgaleri.domain.testing.FakeMediaRepository
import com.example.ortakgaleri.domain.testing.FakeReactionRepository
import com.example.ortakgaleri.domain.testing.expectThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RankMediaUseCaseTest {

    private val at: Instant = Instant.parse("2026-10-05T14:30:00Z")

    private fun media(id: String): MediaItem = MediaItem(
        id = id,
        name = "$id.jpg",
        sizeBytes = 100L,
        spaceId = "s1",
    )

    private fun addMedia(repository: FakeMediaRepository, vararg ids: String) {
        for (id in ids) repository.save(media(id), "s1")
    }

    private fun addDownloads(ledger: FakeDownloadLedger, mediaId: String, vararg memberIds: String) {
        for ((index, memberId) in memberIds.withIndex()) {
            ledger.record(DownloadRecord(mediaId, memberId, at.plusSeconds(index.toLong())))
        }
    }

    private fun addReactions(
        repository: FakeReactionRepository,
        mediaId: String,
        count: Int,
    ) {
        repeat(count) { index ->
            repository.save(
                Reaction(
                    id = "r-$mediaId-$index",
                    mediaId = mediaId,
                    memberId = "reactor-$index",
                    type = ReactionType.entries[index % ReactionType.entries.size],
                    createdAt = at.plusSeconds(index.toLong()),
                ),
            )
        }
    }

    private fun useCase(
        mediaRepository: FakeMediaRepository,
        reactionRepository: FakeReactionRepository,
        downloadLedger: FakeDownloadLedger,
        scorer: EngagementScorer,
    ): RankMediaUseCase = RankMediaUseCase(
        mediaRepository = mediaRepository,
        reactionRepository = reactionRepository,
        downloadLedger = downloadLedger,
        scorer = scorer,
    )

    @Test
    fun ranksTopTenByInjectedWeightedScorerWithOneBasedRanks() {
        val mediaRepository = FakeMediaRepository()
        val reactionRepository = FakeReactionRepository()
        val ledger = FakeDownloadLedger()
        addMedia(mediaRepository, *Array(12) { "m${(it + 1).toString().padStart(2, '0')}" })
        for (i in 1..12) {
            val id = "m${i.toString().padStart(2, '0')}"
            for (u in 1..i) addDownloads(ledger, id, "u$u")
        }
        val useCase = useCase(
            mediaRepository,
            reactionRepository,
            ledger,
            WeightedEngagementScorer(),
        )

        val top = useCase.execute("s1")

        assertEquals(10, top.size)
        assertEquals((1..10).toList(), top.map { it.rank })
        // Downloads are i distinct users; score = i * 3.
        assertEquals(
            listOf("m12", "m11", "m10", "m09", "m08", "m07", "m06", "m05", "m04", "m03"),
            top.map { it.media.id },
        )
        assertEquals(36.0, top.first().score, 0.0)
        assertEquals(12, top.first().metrics.downloads)
        assertEquals(0, top.first().metrics.reactions)
        assertEquals(9.0, top.last().score, 0.0)
    }

    @Test
    fun sameUsersRepeatedDownloadsCountOnceAndBlankMembersAreIgnored() {
        val mediaRepository = FakeMediaRepository()
        val reactionRepository = FakeReactionRepository()
        val ledger = FakeDownloadLedger()
        addMedia(mediaRepository, "m1", "m2")
        // u1 downloaded m1 twice; u2 once; blank member id ignored; one reaction.
        addDownloads(ledger, "m1", "u1", "u1", "u2", " ")
        addReactions(reactionRepository, "m1", 1)
        addDownloads(ledger, "m2", "u3")
        val useCase = useCase(
            mediaRepository,
            reactionRepository,
            ledger,
            WeightedEngagementScorer(),
        )

        val ranked = useCase.execute("s1")

        val first = ranked.first()
        assertEquals("m1", first.media.id)
        assertEquals(2, first.metrics.downloads)
        assertEquals(1, first.metrics.reactions)
        assertEquals(2 * 3.0 + 1 * 1.0, first.score, 0.0)
        assertEquals(1, ranked.last().metrics.downloads)
        assertEquals(3.0, ranked.last().score, 0.0)
    }

    @Test
    fun swappingStrategyChangesOrderingForSameMetrics() {
        val mediaRepository = FakeMediaRepository()
        val reactionRepository = FakeReactionRepository()
        val ledger = FakeDownloadLedger()
        addMedia(mediaRepository, "m1", "m2")
        addDownloads(ledger, "m1", "u1", "u2")
        addReactions(reactionRepository, "m1", 10)
        addDownloads(ledger, "m2", "u1", "u2", "u3")

        val byDownloads = useCase(
            mediaRepository,
            reactionRepository,
            ledger,
            MostDownloadedScorer(),
        ).execute("s1")
        assertEquals(listOf("m2", "m1"), byDownloads.map { it.media.id })
        assertEquals(3.0, byDownloads.first().score, 0.0)
        assertEquals(2.0, byDownloads.last().score, 0.0)

        val weighted = useCase(
            mediaRepository,
            reactionRepository,
            ledger,
            WeightedEngagementScorer(),
        ).execute("s1")
        assertEquals(listOf("m1", "m2"), weighted.map { it.media.id })
        assertEquals(16.0, weighted.first().score, 0.0)
        assertEquals(9.0, weighted.last().score, 0.0)
    }

    @Test
    fun customInjectedScorerControlsOrder() {
        val mediaRepository = FakeMediaRepository()
        val reactionRepository = FakeReactionRepository()
        val ledger = FakeDownloadLedger()
        addMedia(mediaRepository, "high", "low")
        addDownloads(ledger, "high", "u1", "u2", "u3")
        addDownloads(ledger, "low", "u1")
        val fewestFirst = EngagementScorer { metrics -> -metrics.downloads.toDouble() }

        val ranked = useCase(mediaRepository, reactionRepository, ledger, fewestFirst).execute("s1")

        assertEquals(listOf("low", "high"), ranked.map { it.media.id })
        assertEquals(-1.0, ranked.first().score, 0.0)
        assertEquals(-3.0, ranked.last().score, 0.0)
    }

    @Test
    fun tiesAreBrokenDeterministicallyByMediaId() {
        val mediaRepository = FakeMediaRepository()
        val reactionRepository = FakeReactionRepository()
        val ledger = FakeDownloadLedger()
        addMedia(mediaRepository, "m-b", "m-a", "m-c")
        val useCase = useCase(
            mediaRepository,
            reactionRepository,
            ledger,
            WeightedEngagementScorer(),
        )

        val firstRun = useCase.execute("s1")
        val secondRun = useCase.execute("s1")

        assertEquals(listOf("m-a", "m-b", "m-c"), firstRun.map { it.media.id })
        assertEquals(firstRun, secondRun)
        assertEquals(listOf(1, 2, 3), firstRun.map { it.rank })
    }

    @Test
    fun limitAndEmptySpaceEdgeCases() {
        val mediaRepository = FakeMediaRepository()
        val reactionRepository = FakeReactionRepository()
        val ledger = FakeDownloadLedger()
        addMedia(mediaRepository, "m1", "m2", "m3")
        val useCase = useCase(
            mediaRepository,
            reactionRepository,
            ledger,
            WeightedEngagementScorer(),
        )

        assertTrue(useCase.execute("s1", limit = 0).isEmpty())
        assertEquals(listOf("m1", "m2"), useCase.execute("s1", limit = 2).map { it.media.id })
        assertTrue(useCase.execute("unknown-space").isEmpty())
        expectThrows<IllegalArgumentException> { useCase.execute("s1", limit = -1) }
    }
}
