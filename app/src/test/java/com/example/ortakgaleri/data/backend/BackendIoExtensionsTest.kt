package com.example.ortakgaleri.data.backend

import com.example.ortakgaleri.data.backend.inmemory.InMemoryBackendFactory
import com.example.ortakgaleri.data.backend.localdisk.LocalDiskBackendFactory
import com.example.ortakgaleri.data.upload.BackendMediaStorageAdapter
import com.example.ortakgaleri.domain.port.MediaStorage as DomainMediaStorage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.ConcurrentHashMap

/**
 * Verifies the IO-safe suspend helpers in [uploadSuspend], [downloadSuspend],
 * [deleteSuspend], [existsSuspend] and [subscribeOnIo]. The legacy synchronous bridge
 * (`BackendMediaStorageAdapter`) is kept unchanged and tested alongside.
 */
class BackendIoExtensionsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class ThreadRecordingStorage : DomainMediaStorage {
        private val objects = ConcurrentHashMap<String, ByteArray>()
        private val callThreads = ConcurrentHashMap.newKeySet<Thread>()

        val usedThreads: Set<Thread> get() = callThreads

        private fun recordCurrentThread() {
            callThreads.add(Thread.currentThread())
        }

        override fun upload(key: String, bytes: ByteArray): String {
            recordCurrentThread()
            objects[key] = bytes.copyOf()
            return key
        }

        override fun download(key: String): ByteArray {
            recordCurrentThread()
            return objects[key]?.copyOf() ?: error("missing key: $key")
        }

        override fun delete(key: String) {
            recordCurrentThread()
            objects.remove(key)
        }

        override fun exists(key: String): Boolean {
            recordCurrentThread()
            return objects.containsKey(key)
        }
    }

    @Test
    fun `suspend helpers run off the caller thread and keep sync semantics`() = runTest {
        val storage = ThreadRecordingStorage()
        val callerThread = Thread.currentThread()
        val key = "spaces/space-alpha/originals/m1"
        val bytes = "orijinal-baytlar".toByteArray()

        assertEquals(key, storage.uploadSuspend(key, bytes))
        assertArrayEquals(bytes, storage.downloadSuspend(key))
        assertTrue(storage.existsSuspend(key))
        storage.deleteSuspend(key)
        assertFalse(storage.existsSuspend(key))

        assertTrue(storage.usedThreads.isNotEmpty())
        assertTrue(storage.usedThreads.none { it === callerThread })
        assertNotSame(callerThread, storage.usedThreads.first())
    }

    @Test
    fun `suspend helpers work on top of the unchanged BackendMediaStorageAdapter`() = runTest {
        val adapter: DomainMediaStorage = BackendMediaStorageAdapter(InMemoryBackendFactory().storage())
        val key = "spaces/space-alpha/originals/m1"
        val bytes = "suspending-uyumlu".toByteArray()

        assertEquals(key, adapter.uploadSuspend(key, bytes))
        assertTrue(adapter.existsSuspend(key))
        assertArrayEquals(bytes, adapter.downloadSuspend(key))

        adapter.uploadSuspend(key, "guncel".toByteArray())
        assertArrayEquals("guncel".toByteArray(), adapter.downloadSuspend(key))

        adapter.deleteSuspend(key)
        assertFalse(adapter.existsSuspend(key))
    }

    @Test
    fun `subscribeOnIo delivers journaled local disk events`() = runTest {
        val factory = LocalDiskBackendFactory(tempFolder.newFolder("backend"))
        factory.realtime().publish("space-alpha", "media-uploaded:m1")

        val event = factory.realtime().subscribeOnIo("space-alpha").first()

        assertEquals("space-alpha", event.topic)
        assertEquals("media-uploaded:m1", event.payload)
    }
}
