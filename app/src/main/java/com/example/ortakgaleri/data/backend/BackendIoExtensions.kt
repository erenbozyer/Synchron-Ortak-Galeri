package com.example.ortakgaleri.data.backend

import com.example.ortakgaleri.domain.port.MediaStorage as DomainMediaStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * IO-safe suspend API around the synchronous domain [DomainMediaStorage] port.
 *
 * The domain port is synchronous (`upload/download/delete/exists`) and the existing
 * `data/upload/BackendMediaStorageAdapter` bridges it to the suspend backend family via
 * `runBlocking`; those legacy signatures stay unchanged for backward compatibility.
 *
 * Repository/ViewModel code should prefer these helpers instead, so the blocking bridge
 * always runs on [Dispatchers.IO] and never on the main thread:
 *
 * ```
 * import com.example.ortakgaleri.data.backend.uploadSuspend
 *
 * val key = mediaStorage.uploadSuspend(storageKey, originalBytes)
 * ```
 */

/** Stores [bytes] under [key] (upsert) on [Dispatchers.IO]; returns the stored key. */
suspend fun DomainMediaStorage.uploadSuspend(key: String, bytes: ByteArray): String =
    withContext(Dispatchers.IO) { upload(key, bytes) }

/** Reads the exact bytes stored at [key] on [Dispatchers.IO]. */
suspend fun DomainMediaStorage.downloadSuspend(key: String): ByteArray =
    withContext(Dispatchers.IO) { download(key) }

/** Deletes the object at [key] (no-op if missing) on [Dispatchers.IO]. */
suspend fun DomainMediaStorage.deleteSuspend(key: String) {
    withContext(Dispatchers.IO) { delete(key) }
}

/** Returns whether an object exists at [key] on [Dispatchers.IO]. */
suspend fun DomainMediaStorage.existsSuspend(key: String): Boolean =
    withContext(Dispatchers.IO) { exists(key) }

/**
 * Collects a [RealtimeChannel] subscription on [Dispatchers.IO].
 *
 * [RealtimeChannel] itself is already a suspend/cold-flow API; this helper is only needed for
 * the local-disk family, which reads its event journal when collection starts. UI code
 * collecting on the main thread should use this instead of [RealtimeChannel.subscribe].
 */
fun RealtimeChannel.subscribeOnIo(topic: String): Flow<RealtimeEvent> =
    subscribe(topic).flowOn(Dispatchers.IO)
