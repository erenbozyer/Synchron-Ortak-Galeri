package com.example.ortakgaleri.data.backend.inmemory

import com.example.ortakgaleri.data.backend.MediaKey
import com.example.ortakgaleri.data.backend.RemoteDataSource
import com.example.ortakgaleri.data.backend.RemoteMediaRecord
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class InMemoryRemoteDataSource : RemoteDataSource {

    private val mutex = Mutex()
    private val records = LinkedHashMap<MediaKey, RemoteMediaRecord>()

    override suspend fun upsert(record: RemoteMediaRecord) {
        mutex.withLock { records[record.key] = record }
    }

    override suspend fun find(key: MediaKey): RemoteMediaRecord? = mutex.withLock {
        records[key]
    }

    override suspend fun listBySpace(spaceId: String): List<RemoteMediaRecord> = mutex.withLock {
        records.values
            .filter { it.key.spaceId == spaceId }
            .sortedBy { it.key.mediaId }
    }

    override suspend fun remove(key: MediaKey): Boolean = mutex.withLock {
        records.remove(key) != null
    }
}
