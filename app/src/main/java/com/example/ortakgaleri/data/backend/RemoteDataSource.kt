package com.example.ortakgaleri.data.backend

import java.time.Instant

/** Index record of one uploaded media item as the backend knows it. */
data class RemoteMediaRecord(
    val key: MediaKey,
    val displayName: String,
    val contentType: String,
    val sizeBytes: Long,
    val uploadedAt: Instant,
    val uploadedBy: String? = null,
    val expiresAt: Instant?,
)

/** Structured (queryable) data port of the backend family; binary payloads live in [MediaStorage]. */
interface RemoteDataSource {

    /** Idempotent upsert by [RemoteMediaRecord.key]. */
    suspend fun upsert(record: RemoteMediaRecord)

    suspend fun find(key: MediaKey): RemoteMediaRecord?

    /** Records of one space, ordered by `mediaId`. */
    suspend fun listBySpace(spaceId: String): List<RemoteMediaRecord>

    /** @return true if a record was removed. */
    suspend fun remove(key: MediaKey): Boolean
}
