package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.data.backend.MediaKey
import com.example.ortakgaleri.data.backend.MediaStorage as BackendMediaStorage
import com.example.ortakgaleri.data.backend.RemoteDataSource
import com.example.ortakgaleri.data.backend.RemoteMediaRecord
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.repository.MediaRepository
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * Repository adapter mapping the backend family's [RemoteDataSource] records and
 * [BackendMediaStorage] objects to/from the domain's [MediaItem]/[MediaRepository].
 *
 * Metadata lives in the backend `RemoteDataSource` (mapped 1:1 to
 * [RemoteMediaRecord]); a tiny local index (`media-index.tsv`) resolves
 * `findById(mediaId)` because the backend query API is space-scoped.
 * The domain port is synchronous, so suspend backend calls are bridged with
 * `runBlocking` exactly like `BackendMediaStorageAdapter`; callers must run off
 * the main thread for large operations.
 */
class BackendMediaRepository(
    private val remote: RemoteDataSource,
    private val storage: BackendMediaStorage,
    private val rootDir: File,
) : MediaRepository {

    private val lock = Any()
    private val indexFile: File get() = File(rootDir, INDEX_FILE_NAME)
    private val mediaToSpace = LinkedHashMap<String, String>()

    init {
        loadIndex()
    }

    override fun save(media: MediaItem, spaceId: String) {
        synchronized(lock) {
            mediaToSpace[media.id] = spaceId
            persistIndex()
        }
        runBlocking { remote.upsert(toRemoteRecord(media, spaceId)) }
    }

    override fun findById(mediaId: String): MediaItem? {
        val spaceId = synchronized(lock) { mediaToSpace[mediaId] } ?: return null
        val record = runBlocking { remote.find(MediaKey(spaceId, mediaId)) } ?: return null
        return toDomain(record)
    }

    override fun findBySpace(spaceId: String): List<MediaItem> =
        runBlocking { remote.listBySpace(spaceId) }.map(::toDomain)

    override fun delete(mediaId: String) {
        val spaceId = synchronized(lock) {
            val removed = mediaToSpace.remove(mediaId)
            if (removed != null) persistIndex()
            removed
        }
        if (spaceId != null) {
            runBlocking { remote.remove(MediaKey(spaceId, mediaId)) }
        }
    }

    private fun toRemoteRecord(media: MediaItem, spaceId: String): RemoteMediaRecord =
        RemoteMediaRecord(
            key = MediaKey(spaceId = spaceId, mediaId = media.id),
            displayName = media.name,
            contentType = media.mimeType,
            sizeBytes = media.sizeBytes,
            uploadedAt = media.uploadedAt,
            uploadedBy = media.uploadedBy,
            expiresAt = null,
        )

    private fun toDomain(record: RemoteMediaRecord): MediaItem {
        val spaceId = record.key.spaceId
        val mediaId = record.key.mediaId
        val storageKey = originalStorageKey(spaceId, mediaId)
        val thumbnailKey = runBlocking {
            val thumbMediaId = "$mediaId$THUMBNAIL_SUFFIX"
            if (storage.exists(MediaKey(spaceId, thumbMediaId))) {
                originalStorageKey(spaceId, thumbMediaId)
            } else {
                null
            }
        }
        return MediaItem(
            id = mediaId,
            name = record.displayName,
            sizeBytes = record.sizeBytes,
            mimeType = record.contentType,
            storageKey = storageKey,
            thumbnailKey = thumbnailKey,
            uploadedAt = record.uploadedAt,
            uploadedBy = record.uploadedBy,
            spaceId = spaceId,
        )
    }

    private fun loadIndex() = synchronized(lock) {
        mediaToSpace.clear()
        for (line in readRepositoryLines(indexFile)) {
            val fields = RepositoryCodec.decodeFields(line, 2) ?: continue
            runCatching {
                mediaToSpace[RepositoryCodec.decode(fields[0])] = RepositoryCodec.decode(fields[1])
            }
        }
    }

    private fun persistIndex() = synchronized(lock) {
        val text = mediaToSpace.entries.joinToString(separator = "\n") { (mediaId, spaceId) ->
            RepositoryCodec.encodeFields(
                RepositoryCodec.encode(mediaId),
                RepositoryCodec.encode(spaceId),
            )
        }
        writeRepositoryFileAtomically(indexFile, text.toByteArray(Charsets.UTF_8))
    }

    companion object {
        private const val INDEX_FILE_NAME = "media-index.tsv"
        private const val THUMBNAIL_SUFFIX = ".thumb.webp"

        fun originalStorageKey(spaceId: String, mediaId: String): String =
            "spaces/$spaceId/originals/$mediaId"
    }
}
