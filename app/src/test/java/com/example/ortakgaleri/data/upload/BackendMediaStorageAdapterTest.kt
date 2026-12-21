package com.example.ortakgaleri.data.upload

import com.example.ortakgaleri.data.backend.MediaKey
import com.example.ortakgaleri.data.backend.inmemory.InMemoryBackendFactory
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.port.ExifReader
import com.example.ortakgaleri.domain.port.UploadRequest
import java.io.File
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackendMediaStorageAdapterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun keyMapping_spacesOriginalsToMediaKey() {
        assertEquals(
            MediaKey("space-1", "media-1"),
            BackendMediaStorageAdapter.toMediaKey("spaces/space-1/originals/media-1"),
        )
        assertEquals(
            MediaKey("space-1", "media-1.thumb.webp"),
            BackendMediaStorageAdapter.toMediaKey("spaces/space-1/originals/media-1.thumb.webp"),
        )
        assertEquals(MediaKey("a", "b"), BackendMediaStorageAdapter.toMediaKey("a/b"))
        assertEquals(MediaKey("", "lonely"), BackendMediaStorageAdapter.toMediaKey("lonely"))
    }

    @Test
    fun contentType_guessedFromKey() {
        assertEquals("image/webp", BackendMediaStorageAdapter.guessContentType("x.thumb.webp"))
        assertEquals("image/jpeg", BackendMediaStorageAdapter.guessContentType("x.jpg"))
        assertEquals("image/heic", BackendMediaStorageAdapter.guessContentType("x.heic"))
    }

    @Test
    fun adapter_roundTripsBytesThroughInMemoryBackend() = runBlocking {
        val backend = InMemoryBackendFactory().storage()
        val adapter = BackendMediaStorageAdapter(backend)
        val key = "spaces/space-1/originals/media-1"
        val bytes = "orijinal-baytlar".toByteArray()

        assertEquals(key, adapter.upload(key, bytes))
        assertTrue(adapter.exists(key))
        assertArrayEquals(bytes, adapter.download(key))
        assertArrayEquals(bytes, backend.get(MediaKey("space-1", "media-1")))

        // Aynı anahtara ikinci yükleme upsert: tek nesne, yeni baytlar.
        val newBytes = "guncel".toByteArray()
        adapter.upload(key, newBytes)
        assertArrayEquals(newBytes, adapter.download(key))

        adapter.delete(key)
        assertFalse(adapter.exists(key))
    }

    @Test
    fun pipelineAndAdapter_workWithBackendFamily() {
        val storage = BackendMediaStorageAdapter(InMemoryBackendFactory().storage())
        val pipeline = UploadPipeline.build(
            storage = storage,
            exifReader = ExifReader { mapOf("DateTimeOriginal" to "2024:05:17 14:23:45") },
            thumbnailEncoder = ThumbnailEncoder { _, _ -> "webp".toByteArray() },
        )
        val request = UploadRequest(
            mediaId = "m-1",
            spaceId = "s-1",
            name = "a.jpg",
            mimeType = "image/jpeg",
            uploadedBy = "u",
            uploadedAt = Instant.parse("2024-05-17T11:23:45Z"),
            bytes = "jpeg".toByteArray(),
        )

        val result = pipeline.upload(request)

        assertArrayEquals("jpeg".toByteArray(), storage.download(result.storageKey))
        assertArrayEquals("webp".toByteArray(), storage.download(result.thumbnailKey!!))
        assertEquals(Hashing.sha256Hex("jpeg".toByteArray()), result.sha256)
        assertEquals("2024:05:17 14:23:45", result.exif["DateTimeOriginal"])
    }

    @Test
    fun originalProxy_readsCacheFromDiskAndServesSecondCallOffline() = runBlocking {
        val storage = BackendMediaStorageAdapter(InMemoryBackendFactory().storage())
        val cacheRoot = File(tmp.root, "cache")
        val dao = com.example.ortakgaleri.data.proxy.FakeMediaCacheDao()
        val clock = com.example.ortakgaleri.data.proxy.TestClock(Instant.parse("2024-05-17T11:23:45Z"))
        val proxy = com.example.ortakgaleri.data.proxy.OriginalMediaProxy(storage, dao, clock, cacheRoot)
        val bytes = "orijinal".toByteArray()
        val key = "spaces/s-1/originals/m-1"
        val thumb = "thumb-webp".toByteArray()
        storage.upload(key, bytes)
        storage.upload("$key.thumb.webp", thumb)
        val media = MediaItem(
            id = "m-1",
            name = "a.jpg",
            sizeBytes = bytes.size.toLong(),
            storageKey = key,
            thumbnailKey = "$key.thumb.webp",
            uploadedAt = clock.now(),
            spaceId = "s-1",
            sha256 = Hashing.sha256Hex(bytes),
        )

        assertArrayEquals(thumb, proxy.thumbnail(media))
        assertArrayEquals(bytes, proxy.original(media))
        // Backend nesnesi silinse bile önbellekten okunur.
        storage.delete(key)
        assertArrayEquals(bytes, proxy.original(media))
    }
}
