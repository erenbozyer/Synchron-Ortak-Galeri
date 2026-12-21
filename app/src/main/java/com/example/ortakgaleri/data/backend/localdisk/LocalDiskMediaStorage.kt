package com.example.ortakgaleri.data.backend.localdisk

import com.example.ortakgaleri.data.backend.MediaKey
import com.example.ortakgaleri.data.backend.MediaNotFoundException
import com.example.ortakgaleri.data.backend.MediaStorage
import com.example.ortakgaleri.data.backend.StoredMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant

/**
 * File-per-object storage: `<rootDir>/<spaceId>/<mediaId>/data.bin` plus `meta.txt`
 * (content type, size, timestamps). Ids are base64url-encoded so no path character is special.
 * Writes go through `*.part` + atomic rename (§5), so a crash never leaves a half-written
 * object under its final name.
 */
internal class LocalDiskMediaStorage(
    private val rootDir: File,
    private val now: () -> Instant,
) : MediaStorage {

    private val mutex = Mutex()

    private fun objectDir(key: MediaKey): File =
        File(File(rootDir, DiskCodec.encode(key.spaceId)), DiskCodec.encode(key.mediaId))

    private fun dataFile(key: MediaKey): File = File(objectDir(key), DATA_FILE_NAME)

    private fun metaFile(key: MediaKey): File = File(objectDir(key), META_FILE_NAME)

    override suspend fun put(
        key: MediaKey,
        bytes: ByteArray,
        contentType: String,
        expiresAt: Instant?,
    ): StoredMedia = withContext(Dispatchers.IO) {
        mutex.withLock {
            val meta = StoredMedia(
                key = key,
                contentType = contentType,
                sizeBytes = bytes.size.toLong(),
                uploadedAt = now(),
                expiresAt = expiresAt,
            )
            // Bytes first, metadata second: an interrupted upload is invisible instead of half-valid.
            writeAtomically(dataFile(key), bytes)
            writeAtomically(metaFile(key), encodeMeta(meta).toByteArray(Charsets.UTF_8))
            meta
        }
    }

    override suspend fun get(key: MediaKey): ByteArray = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = dataFile(key)
            if (!file.isFile) throw MediaNotFoundException(key)
            file.readBytes()
        }
    }

    override suspend fun metadata(key: MediaKey): StoredMedia = withContext(Dispatchers.IO) {
        mutex.withLock {
            readMeta(key) ?: throw MediaNotFoundException(key)
        }
    }

    override suspend fun exists(key: MediaKey): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock { readMeta(key) != null }
    }

    override suspend fun delete(key: MediaKey): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val existed = metaFile(key).isFile || dataFile(key).isFile
            if (existed) objectDir(key).deleteRecursively()
            existed
        }
    }

    override suspend fun list(spaceId: String): List<StoredMedia> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val spaceDir = File(rootDir, DiskCodec.encode(spaceId))
            val objectDirs = spaceDir.listFiles { file -> file.isDirectory } ?: return@withLock emptyList()
            objectDirs
                .mapNotNull { dir ->
                    val mediaId = runCatching { DiskCodec.decode(dir.name) }.getOrNull()
                        ?: return@mapNotNull null
                    readMeta(MediaKey(spaceId, mediaId))
                }
                .sortedBy { it.key.mediaId }
        }
    }

    override suspend fun deleteExpired(): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = now()
            var removed = 0
            val spaceDirs = rootDir.listFiles { file -> file.isDirectory } ?: return@withLock 0
            for (spaceDir in spaceDirs) {
                val spaceId = runCatching { DiskCodec.decode(spaceDir.name) }.getOrNull() ?: continue
                val objectDirs = spaceDir.listFiles { file -> file.isDirectory } ?: continue
                for (objectDir in objectDirs) {
                    val mediaId = runCatching { DiskCodec.decode(objectDir.name) }.getOrNull() ?: continue
                    val meta = readMeta(MediaKey(spaceId, mediaId)) ?: continue
                    if (meta.isExpired(current) && objectDir.deleteRecursively()) {
                        removed++
                    }
                }
            }
            removed
        }
    }

    private fun readMeta(key: MediaKey): StoredMedia? {
        val meta = metaFile(key)
        if (!meta.isFile || !dataFile(key).isFile) return null
        val fields = parseKeyValueLines(meta.readText(Charsets.UTF_8))
        val contentType = fields["contentType"]
            ?.let { runCatching { DiskCodec.decode(it) }.getOrNull() }
            ?: return null
        val sizeBytes = fields["sizeBytes"]?.toLongOrNull() ?: return null
        val uploadedAt = fields["uploadedAt"]?.toLongOrNull() ?: return null
        val expiresAt = fields["expiresAt"]?.takeIf { it.isNotBlank() }?.toLongOrNull()
        return StoredMedia(
            key = key,
            contentType = contentType,
            sizeBytes = sizeBytes,
            uploadedAt = Instant.ofEpochMilli(uploadedAt),
            expiresAt = expiresAt?.let(Instant::ofEpochMilli),
        )
    }

    private fun encodeMeta(meta: StoredMedia): String = buildString {
        append("contentType=").append(DiskCodec.encode(meta.contentType)).append('\n')
        append("sizeBytes=").append(meta.sizeBytes).append('\n')
        append("uploadedAt=").append(meta.uploadedAt.toEpochMilli()).append('\n')
        append("expiresAt=").append(meta.expiresAt?.toEpochMilli() ?: "").append('\n')
    }

    private companion object {
        const val DATA_FILE_NAME = "data.bin"
        const val META_FILE_NAME = "meta.txt"
    }
}
