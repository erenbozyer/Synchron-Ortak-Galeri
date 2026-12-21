package com.example.ortakgaleri.data.backend.localdisk

import com.example.ortakgaleri.data.backend.MediaKey
import com.example.ortakgaleri.data.backend.RemoteDataSource
import com.example.ortakgaleri.data.backend.RemoteMediaRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant

/** Media index persisted as a base64-encoded TSV file; each mutation rewrites atomically. */
internal class LocalDiskRemoteDataSource(
    private val rootDir: File,
) : RemoteDataSource {

    private val mutex = Mutex()
    private val recordsFile: File get() = File(rootDir, RECORDS_FILE_NAME)

    override suspend fun upsert(record: RemoteMediaRecord) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val records = readAll().toMutableMap()
                records[record.key] = record
                persist(records.values)
            }
        }
    }

    override suspend fun find(key: MediaKey): RemoteMediaRecord? = withContext(Dispatchers.IO) {
        mutex.withLock { readAll()[key] }
    }

    override suspend fun listBySpace(spaceId: String): List<RemoteMediaRecord> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                readAll().values
                    .filter { it.key.spaceId == spaceId }
                    .sortedBy { it.key.mediaId }
            }
        }

    override suspend fun remove(key: MediaKey): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val records = readAll().toMutableMap()
            val removed = records.remove(key) != null
            if (removed) persist(records.values)
            removed
        }
    }

    private fun readAll(): LinkedHashMap<MediaKey, RemoteMediaRecord> {
        val result = LinkedHashMap<MediaKey, RemoteMediaRecord>()
        val file = recordsFile
        if (!file.isFile) return result
        file.readLines(Charsets.UTF_8).forEach { line ->
            if (line.isNotBlank()) decodeRecord(line)?.let { record -> result[record.key] = record }
        }
        return result
    }

    private fun persist(records: Collection<RemoteMediaRecord>) {
        val text = records.joinToString(separator = "") { record -> encodeRecord(record) + "\n" }
        writeAtomically(recordsFile, text.toByteArray(Charsets.UTF_8))
    }

    private fun encodeRecord(record: RemoteMediaRecord): String = listOf(
        DiskCodec.encode(record.key.spaceId),
        DiskCodec.encode(record.key.mediaId),
        DiskCodec.encode(record.displayName),
        DiskCodec.encode(record.contentType),
        record.sizeBytes.toString(),
        record.uploadedAt.toEpochMilli().toString(),
        record.uploadedBy?.let(DiskCodec::encode) ?: "",
        record.expiresAt?.toEpochMilli()?.toString() ?: "",
    ).joinToString(separator = "\t")

    private fun decodeRecord(line: String): RemoteMediaRecord? {
        val parts = line.split('\t')
        if (parts.size != FIELD_COUNT) return null
        return runCatching {
            RemoteMediaRecord(
                key = MediaKey(
                    spaceId = DiskCodec.decode(parts[0]),
                    mediaId = DiskCodec.decode(parts[1]),
                ),
                displayName = DiskCodec.decode(parts[2]),
                contentType = DiskCodec.decode(parts[3]),
                sizeBytes = parts[4].toLong(),
                uploadedAt = Instant.ofEpochMilli(parts[5].toLong()),
                uploadedBy = parts[6].takeIf { it.isNotEmpty() }?.let(DiskCodec::decode),
                expiresAt = parts[7].takeIf { it.isNotEmpty() }?.let { Instant.ofEpochMilli(it.toLong()) },
            )
        }.getOrNull()
    }

    private companion object {
        const val RECORDS_FILE_NAME = "records.tsv"
        const val FIELD_COUNT = 8
    }
}
