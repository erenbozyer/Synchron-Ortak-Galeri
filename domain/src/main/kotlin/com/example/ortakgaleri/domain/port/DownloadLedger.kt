package com.example.ortakgaleri.domain.port

import java.time.Instant

/**
 * One download event. Multiple rows for the same `(mediaId, memberId)` are
 * allowed; the domain counts each member at most once per media item.
 */
data class DownloadRecord(
    val mediaId: String,
    val memberId: String,
    val downloadedAt: Instant,
)

/**
 * Port for recording who downloaded which original file (F10 "En İyi 10").
 *
 * The domain rule lives in [com.example.ortakgaleri.domain.usecase.RankMediaUseCase]:
 * it derives download counts from distinct non-blank [DownloadRecord.memberId]
 * values, so repeated downloads by the same user count once regardless of
 * whether the implementation appends every event or deduplicates on write.
 * The Android/Room or file-backed adapter belongs to `:app`.
 */
interface DownloadLedger {
    /** Appends/records one download; implementations may upsert on `(mediaId, memberId)`. */
    fun record(record: DownloadRecord)

    /** All recorded downloads for [mediaId]. */
    fun findByMedia(mediaId: String): List<DownloadRecord>
}
