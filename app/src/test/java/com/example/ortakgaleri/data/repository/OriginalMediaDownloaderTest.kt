package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.data.proxy.OriginalMediaProxy
import com.example.ortakgaleri.data.upload.Hashing
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.port.GalleryWriteResult
import com.example.ortakgaleri.domain.port.GalleryWriter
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

class OriginalMediaDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val now = Instant.parse("2026-12-20T10:00:00Z")
    private val clock = TestClock(now)

    private fun fixture(
        bytes: ByteArray,
        writer: GalleryWriter?,
    ): Pair<OriginalMediaDownloader, MediaItem> {
        val storage = TestMediaStorage()
        val media = MediaItem(
            id = "m1",
            name = "photo.jpg",
            sizeBytes = bytes.size.toLong(),
            mimeType = "image/jpeg",
            storageKey = "spaces/s1/originals/m1",
            uploadedAt = now,
            spaceId = "s1",
            sha256 = Hashing.sha256Hex(bytes),
        )
        storage.upload(media.storageKey, bytes)
        val proxy = OriginalMediaProxy(
            storage = storage,
            mediaCacheDao = TestMediaCacheDao(),
            clock = clock,
            cacheRoot = tempFolder.newFolder("cache"),
        )
        val downloader = OriginalMediaDownloader(
            proxy = proxy,
            galleryWriter = writer,
            fallbackDir = File(tempFolder.root, "downloads"),
        )
        return downloader to media
    }

    @Test
    fun `prefers gallery writer and passes the original bytes untouched`() = runBlocking {
        val bytes = "original-photo-bytes".toByteArray()
        var captured: ByteArray? = null
        val writer = GalleryWriter { media, payload, exif ->
            captured = payload
            GalleryWriteResult(uri = "content://media/1", sizeBytes = payload.size.toLong(), sha256 = media.sha256)
        }
        val (downloader, media) = fixture(bytes, writer)

        val result = downloader.download(media)

        assertTrue(result.viaGallery)
        assertEquals("content://media/1", result.location)
        assertArrayEquals(bytes, captured)
    }

    @Test
    fun `falls back to app folder when MediaStore write fails`() = runBlocking {
        val bytes = "fallback-bytes".toByteArray()
        val failingWriter = GalleryWriter { _, _, _ -> error("MediaStore unavailable") }
        val (downloader, media) = fixture(bytes, failingWriter)

        val result = downloader.download(media)

        assertFalse(result.viaGallery)
        val file = File(result.location)
        assertTrue(file.isFile)
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(bytes.size.toLong(), result.sizeBytes)
    }

    @Test
    fun `works without a gallery writer`() = runBlocking {
        val bytes = "no-writer".toByteArray()
        val (downloader, media) = fixture(bytes, writer = null)

        val result = downloader.download(media)

        assertFalse(result.viaGallery)
        assertArrayEquals(bytes, File(result.location).readBytes())
    }
}
