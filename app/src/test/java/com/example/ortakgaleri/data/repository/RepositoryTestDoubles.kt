package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.data.local.MediaCacheDao
import com.example.ortakgaleri.data.local.MediaCacheEntity
import com.example.ortakgaleri.domain.port.Clock
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Controllable clock for repository/presentation tests. */
class TestClock(var current: Instant) : Clock {
    override fun now(): Instant = current
}

/** In-memory [MediaCacheDao] used by repository/presentation tests. */
class TestMediaCacheDao : MediaCacheDao {
    val rows = LinkedHashMap<String, MediaCacheEntity>()

    override suspend fun upsert(entity: MediaCacheEntity) {
        rows[entity.mediaId] = entity
    }

    override suspend fun insertIgnore(entity: MediaCacheEntity): Long =
        if (rows.containsKey(entity.mediaId)) -1L else {
            rows[entity.mediaId] = entity
            1L
        }

    override suspend fun update(entity: MediaCacheEntity) {
        rows[entity.mediaId] = entity
    }

    override suspend fun byId(mediaId: String): MediaCacheEntity? = rows[mediaId]

    override fun observeById(mediaId: String): Flow<MediaCacheEntity?> =
        MutableStateFlow(rows[mediaId])

    override fun observeByFolder(folderId: String): Flow<List<MediaCacheEntity>> =
        MutableStateFlow(rows.values.filter { it.folderId == folderId })

    override suspend fun byFolder(folderId: String): List<MediaCacheEntity> =
        rows.values.filter { it.folderId == folderId }

    override suspend fun findBySha256(sha256: String): List<MediaCacheEntity> =
        rows.values.filter { it.sha256 == sha256 }

    override suspend fun withCachedOriginals(): List<MediaCacheEntity> =
        rows.values.filter { it.originalLocalPath != null }

    override suspend fun setThumbnail(
        mediaId: String,
        localPath: String,
        remoteKey: String?,
        updatedAtEpochMs: Long,
    ) {
        val row = rows[mediaId] ?: return
        rows[mediaId] = row.copy(
            thumbnailLocalPath = localPath,
            thumbnailRemoteKey = remoteKey ?: row.thumbnailRemoteKey,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    override suspend fun setOriginalCached(
        mediaId: String,
        localPath: String,
        sha256: String,
        cachedAtEpochMs: Long,
        updatedAtEpochMs: Long,
    ) {
        val row = rows[mediaId] ?: return
        rows[mediaId] = row.copy(
            originalLocalPath = localPath,
            originalCachedSha256 = sha256,
            originalCachedAtEpochMs = cachedAtEpochMs,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    override suspend fun evictOriginal(mediaId: String, updatedAtEpochMs: Long) {
        val row = rows[mediaId] ?: return
        rows[mediaId] = row.copy(
            originalLocalPath = null,
            originalCachedSha256 = null,
            originalCachedAtEpochMs = null,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    override suspend fun evictThumbnail(mediaId: String, updatedAtEpochMs: Long) {
        val row = rows[mediaId] ?: return
        rows[mediaId] = row.copy(
            thumbnailLocalPath = null,
            thumbnailRemoteKey = null,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    override suspend fun delete(mediaId: String) {
        rows.remove(mediaId)
    }

    override suspend fun deleteFolder(folderId: String) {
        rows.entries.removeAll { it.value.folderId == folderId }
    }
}
