package com.example.ortakgaleri.data.proxy

import com.example.ortakgaleri.data.upload.Hashing
import com.example.ortakgaleri.data.upload.InMemoryMediaStorage
import com.example.ortakgaleri.domain.model.MediaItem
import java.io.File
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OriginalMediaProxyTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val now = Instant.parse("2024-05-17T11:23:45Z")
    private val clock = TestClock(now)

    private fun media(
        id: String = "media-1",
        sha256: String? = null,
        thumbnailKey: String? = "spaces/s/thumb/$id.webp",
    ) = MediaItem(
        id = id,
        name = "photo.jpg",
        sizeBytes = 5,
        mimeType = "image/jpeg",
        storageKey = "spaces/s/originals/$id",
        thumbnailKey = thumbnailKey,
        uploadedAt = now,
        spaceId = "space-1",
        sha256 = sha256,
    )

    @Test
    fun thumbnail_servesPreviewWithoutTouchingOriginal_thenCaches() = runBlocking {
        val storage = InMemoryMediaStorage().apply {
            objects["spaces/s/thumb/media-1.webp"] = "thumb".toByteArray()
            // Orijinal depoda YOK: proxy orijinali indirmeye kalksa NoSuchElementException atardı.
        }
        val dao = FakeMediaCacheDao()
        val proxy = OriginalMediaProxy(storage, dao, clock, tmp.root)

        val first = proxy.thumbnail(media())
        assertArrayEquals("thumb".toByteArray(), first)
        assertEquals(listOf("spaces/s/thumb/media-1.webp"), storage.downloadCalls)
        val row = dao.rows["media-1"]
        assertNotNull(row)
        assertTrue(File(row!!.thumbnailLocalPath!!).isFile)

        val second = proxy.thumbnail(media())
        assertArrayEquals("thumb".toByteArray(), second)
        assertEquals("ikinci çağrı önbellekten gelmeli", 1, storage.downloadCalls.size)
    }

    @Test
    fun thumbnail_returnsNullWhenNoThumbnailKeyOrDownloadFails() = runBlocking {
        val storage = InMemoryMediaStorage()
        val proxy = OriginalMediaProxy(storage, FakeMediaCacheDao(), clock, tmp.root)

        assertNull(proxy.thumbnail(media(thumbnailKey = null)))
        assertTrue(storage.downloadCalls.isEmpty())

        // Anahtar var ama depoda yok → null, exception yok.
        assertNull(proxy.thumbnail(media(id = "missing-thumb", thumbnailKey = "nope")))
        assertEquals(listOf("nope"), storage.downloadCalls)
    }

    @Test
    fun original_downloadsOnDemandVerifiesShaAndCaches() = runBlocking {
        val originalBytes = "original-bytes".toByteArray()
        val sha = Hashing.sha256Hex(originalBytes)
        val storage = InMemoryMediaStorage().apply {
            objects["spaces/s/originals/media-1"] = originalBytes
        }
        val dao = FakeMediaCacheDao()
        val proxy = OriginalMediaProxy(storage, dao, clock, tmp.root)
        val item = media(sha256 = sha)

        val first = proxy.original(item)
        assertArrayEquals(originalBytes, first)
        assertEquals(listOf("spaces/s/originals/media-1"), storage.downloadCalls)
        val row = dao.rows["media-1"]!!
        val cachedFile = File(row.originalLocalPath!!)
        assertTrue(cachedFile.isFile)
        assertEquals(sha, row.originalCachedSha256)
        assertFalse(row.originalLocalPath!!.endsWith(".part"))

        val second = proxy.original(item)
        assertArrayEquals(originalBytes, second)
        assertEquals("ikinci çağrı önbellekten gelmeli", 1, storage.downloadCalls.size)
    }

    @Test
    fun original_rejectsIntegrityMismatchAndLeavesNoCacheFile() = runBlocking {
        val storage = InMemoryMediaStorage().apply {
            objects["spaces/s/originals/media-1"] = "tampered".toByteArray()
        }
        val dao = FakeMediaCacheDao()
        val proxy = OriginalMediaProxy(storage, dao, clock, tmp.root)
        val item = media(sha256 = Hashing.sha256Hex("expected".toByteArray()))

        val error = assertThrows(OriginalMediaProxy.MediaIntegrityException::class.java) {
            runBlocking { proxy.original(item) }
        }
        assertEquals("media-1", error.mediaId)
        assertNull(dao.rows["media-1"]?.originalLocalPath)
        val originalsDir = File(tmp.root, "originals")
        if (originalsDir.exists()) {
            assertTrue(originalsDir.walkTopDown().none { it.isFile })
        }
    }

    @Test
    fun original_detectsCorruptCacheAndRedownloads() = runBlocking {
        val good = "good-bytes".toByteArray()
        val sha = Hashing.sha256Hex(good)
        val storage = InMemoryMediaStorage().apply {
            objects["spaces/s/originals/media-1"] = good
        }
        val dao = FakeMediaCacheDao()
        val proxy = OriginalMediaProxy(storage, dao, clock, tmp.root)
        val item = media(sha256 = sha)

        proxy.original(item)
        val cached = File(dao.rows["media-1"]!!.originalLocalPath!!)
        cached.writeBytes("corrupted-on-disk".toByteArray())

        val redownloaded = proxy.original(item)
        assertArrayEquals(good, redownloaded)
        assertEquals(2, storage.downloadCalls.size)
        assertArrayEquals(good, File(dao.rows["media-1"]!!.originalLocalPath!!).readBytes())
    }

    @Test
    fun originalToFile_usesPartFileAndReturnsTarget() = runBlocking {
        val bytes = "bytes-for-export".toByteArray()
        val storage = InMemoryMediaStorage().apply {
            objects["spaces/s/originals/media-1"] = bytes
        }
        val proxy = OriginalMediaProxy(storage, FakeMediaCacheDao(), clock, tmp.root)
        val target = File(tmp.newFolder("export"), "copy.jpg")

        val result = proxy.originalToFile(media(sha256 = Hashing.sha256Hex(bytes)), target)

        assertEquals(target, result)
        assertArrayEquals(bytes, target.readBytes())
        assertFalse(File(target.parentFile, target.name + ".part").exists())
    }

    @Test
    fun cleanupStaleParts_removesOnlyPartFiles() {
        val proxy = OriginalMediaProxy(InMemoryMediaStorage(), FakeMediaCacheDao(), clock, tmp.root)
        val dir = File(tmp.root, "originals").apply { mkdirs() }
        val stale = File(dir, "stale.bin.part").apply { writeBytes(byteArrayOf(1, 2)) }
        val complete = File(dir, "complete.bin").apply { writeBytes(byteArrayOf(3)) }
        File(dir, "keep.part").apply {
            writeBytes(byteArrayOf(4))
            setLastModified(10_000L)
        }

        assertEquals(2, proxy.cleanupStaleParts())
        assertFalse(stale.exists())
        assertTrue(complete.exists())

        File(dir, "old.part").apply {
            writeBytes(byteArrayOf(5))
            setLastModified(1_000L)
        }
        File(dir, "new.part").apply {
            writeBytes(byteArrayOf(6))
            setLastModified(50_000L)
        }
        assertEquals(1, proxy.cleanupStaleParts(olderThanEpochMs = 10_000L))
        assertFalse(File(dir, "old.part").exists())
        assertTrue(File(dir, "new.part").exists())
    }

    @Test
    fun evictOriginal_removesCachedFileAndClearsRow() = runBlocking {
        val bytes = "abc".toByteArray()
        val storage = InMemoryMediaStorage().apply {
            objects["spaces/s/originals/media-1"] = bytes
        }
        val dao = FakeMediaCacheDao()
        val proxy = OriginalMediaProxy(storage, dao, clock, tmp.root)
        val item = media(sha256 = Hashing.sha256Hex(bytes))
        proxy.original(item)
        val path = dao.rows["media-1"]!!.originalLocalPath!!

        proxy.evictOriginal("media-1")

        assertFalse(File(path).exists())
        assertNull(dao.rows["media-1"]!!.originalLocalPath)
        assertNull(proxy.cachedOriginalFile("media-1"))
    }
}
