package com.example.ortakgaleri.data.backend.inmemory

import com.example.ortakgaleri.data.backend.MediaKey
import com.example.ortakgaleri.data.backend.MediaNotFoundException
import com.example.ortakgaleri.data.backend.MediaStorage
import com.example.ortakgaleri.data.backend.StoredMedia
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

internal class InMemoryMediaStorage(
    private val now: () -> Instant,
) : MediaStorage {

    private class Entry(val meta: StoredMedia, val bytes: ByteArray)

    private val mutex = Mutex()
    private val entries = LinkedHashMap<MediaKey, Entry>()

    override suspend fun put(
        key: MediaKey,
        bytes: ByteArray,
        contentType: String,
        expiresAt: Instant?,
    ): StoredMedia = mutex.withLock {
        val stored = StoredMedia(
            key = key,
            contentType = contentType,
            sizeBytes = bytes.size.toLong(),
            uploadedAt = now(),
            expiresAt = expiresAt,
        )
        entries[key] = Entry(stored, bytes.copyOf())
        stored
    }

    override suspend fun get(key: MediaKey): ByteArray = mutex.withLock {
        entries[key]?.bytes?.copyOf() ?: throw MediaNotFoundException(key)
    }

    override suspend fun metadata(key: MediaKey): StoredMedia = mutex.withLock {
        entries[key]?.meta ?: throw MediaNotFoundException(key)
    }

    override suspend fun exists(key: MediaKey): Boolean = mutex.withLock {
        entries.containsKey(key)
    }

    override suspend fun delete(key: MediaKey): Boolean = mutex.withLock {
        entries.remove(key) != null
    }

    override suspend fun list(spaceId: String): List<StoredMedia> = mutex.withLock {
        entries.values
            .map { it.meta }
            .filter { it.key.spaceId == spaceId }
            .sortedBy { it.key.mediaId }
    }

    override suspend fun deleteExpired(): Int = mutex.withLock {
        val current = now()
        val expiredKeys = entries.values
            .filter { it.meta.isExpired(current) }
            .map { it.meta.key }
        expiredKeys.forEach { entries.remove(it) }
        expiredKeys.size
    }
}
