package com.example.ortakgaleri.data.backend

import java.time.Instant

/**
 * Address of one stored object. `mediaId` is client-generated (UUID) so that
 * re-running the same upload command is an idempotent `put` on the same key (§5).
 *
 * The domain port [com.example.ortakgaleri.domain.port.MediaStorage] is synchronous and keyed by
 * flat strings; `com.example.ortakgaleri.data.upload.BackendMediaStorageAdapter` bridges the two
 * (`spaces/<spaceId>/originals/<mediaId>` <-> [MediaKey]).
 */
data class MediaKey(
    val spaceId: String,
    val mediaId: String,
) {
    override fun toString(): String = "$spaceId/$mediaId"
}

/** Metadata of one object in [MediaStorage]. The stored bytes are never modified or re-encoded. */
data class StoredMedia(
    val key: MediaKey,
    val contentType: String,
    val sizeBytes: Long,
    val uploadedAt: Instant,
    val expiresAt: Instant?,
) {
    /** `expiresAt == null` means the object never expires. Expiry at the exact instant counts. */
    fun isExpired(now: Instant): Boolean = expiresAt != null && !expiresAt.isAfter(now)
}

class MediaNotFoundException(val key: MediaKey) : NoSuchElementException("Media not found: $key")

/**
 * Binary object storage port of the backend family.
 *
 * Deletion authority: an object is deleted either explicitly via [delete] or by the
 * expiry sweep [deleteExpired]. `expiresAt` is computed by the domain `StoragePolicy`
 * and passed in by the caller; storage never invents its own TTLs.
 */
interface MediaStorage {

    /** Uploads (or replaces) the object at [key]. Same key => upsert, never a duplicate record. */
    suspend fun put(
        key: MediaKey,
        bytes: ByteArray,
        contentType: String = "application/octet-stream",
        expiresAt: Instant? = null,
    ): StoredMedia

    /** Downloads the exact bytes that were uploaded. @throws MediaNotFoundException */
    suspend fun get(key: MediaKey): ByteArray

    /** @throws MediaNotFoundException */
    suspend fun metadata(key: MediaKey): StoredMedia

    suspend fun exists(key: MediaKey): Boolean

    /** @return true if an object was removed, false if the key did not exist. */
    suspend fun delete(key: MediaKey): Boolean

    /** All objects in a space, ordered by `mediaId`. */
    suspend fun list(spaceId: String): List<StoredMedia>

    /** Deletes every object whose `expiresAt <= now()`. @return number of deleted objects. */
    suspend fun deleteExpired(): Int
}
