package com.example.ortakgaleri.data.upload

import com.example.ortakgaleri.domain.port.ExifReader
import com.example.ortakgaleri.domain.port.MediaStorage
import com.example.ortakgaleri.domain.port.MediaUploadResult
import com.example.ortakgaleri.domain.port.MediaUploader
import com.example.ortakgaleri.domain.port.UploadRequest
import java.time.Instant
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadPipelineTest {

    private fun request(mediaId: String = "media-1", bytes: ByteArray = "photo-bytes".toByteArray()) =
        UploadRequest(
            mediaId = mediaId,
            spaceId = "space-1",
            name = "photo.jpg",
            mimeType = "image/jpeg",
            uploadedBy = "user-1",
            uploadedAt = Instant.parse("2024-05-17T11:23:45Z"),
            bytes = bytes,
        )

    @Test
    fun rawUploader_storesExactBytesUnderMediaIdKey_upsertIsIdempotent() {
        val storage = InMemoryMediaStorage()
        val uploader = RawUploader(storage)
        val first = uploader.upload(request(bytes = "v1".toByteArray()))
        val second = uploader.upload(request(bytes = "v2".toByteArray()))

        assertEquals("spaces/space-1/originals/media-1", first.storageKey)
        assertEquals(first.storageKey, second.storageKey)
        assertEquals("aynı mediaId ikinci kayıt oluşturmamalı (upsert)", 1, storage.objects.size)
        assertEquals(2, storage.uploadCalls.size)
        assertArrayEquals("v2".toByteArray(), storage.objects[first.storageKey])
        assertEquals(2L, second.sizeBytes)
        assertNull(second.sha256)
        assertNull(second.thumbnailKey)
        assertTrue(second.exif.isEmpty())
    }

    @Test
    fun checksumUploader_addsSha256AndDelegatesOnce() {
        var innerCalls = 0
        val inner = MediaUploader { req ->
            innerCalls++
            MediaUploadResult(mediaId = req.mediaId, storageKey = "k/${req.mediaId}", sizeBytes = req.bytes.size.toLong())
        }
        val result = ChecksumUploader(inner).upload(request(bytes = "abc".toByteArray()))

        assertEquals(1, innerCalls)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", result.sha256)
        assertEquals("k/media-1", result.storageKey)
    }

    @Test
    fun exifExtractingUploader_attachesExifAndPreservesInnerFields() {
        val bytes = "original-bytes".toByteArray()
        val seenBytes = mutableListOf<ByteArray>()
        val exifReader = ExifReader { b ->
            seenBytes += b
            mapOf("DateTimeOriginal" to "2024:05:17 14:23:45", "GPSLatitudeDegrees" to "41.008200")
        }
        val inner = MediaUploader { req ->
            MediaUploadResult(mediaId = req.mediaId, storageKey = "orig", sizeBytes = req.bytes.size.toLong(), sha256 = "abc")
        }
        val result = ExifExtractingUploader(inner, exifReader).upload(request(bytes = bytes))

        assertArrayEquals(bytes, seenBytes.single())
        assertEquals("orig", result.storageKey)
        assertEquals("abc", result.sha256)
        assertEquals("2024:05:17 14:23:45", result.exif["DateTimeOriginal"])
        assertEquals("41.008200", result.exif["GPSLatitudeDegrees"])
    }

    @Test
    fun exifExtractingUploader_readerFailureDoesNotBlockUpload() {
        val exifReader = ExifReader { throw IllegalArgumentException("bad exif") }
        val inner = MediaUploader { req ->
            MediaUploadResult(mediaId = req.mediaId, storageKey = "orig", sizeBytes = req.bytes.size.toLong())
        }
        val result = ExifExtractingUploader(inner, exifReader).upload(request())
        assertEquals("orig", result.storageKey)
        assertTrue(result.exif.isEmpty())
    }

    @Test
    fun thumbnailUploader_storesWebpUnderDerivedKey_with50KbTarget() {
        val storage = InMemoryMediaStorage()
        val original = MediaUploader { req ->
            MediaUploadResult(mediaId = req.mediaId, storageKey = "spaces/s/originals/m", sizeBytes = req.bytes.size.toLong(), sha256 = "hash")
        }
        val thumbBytes = "webp-thumb".toByteArray()
        var seenMax = -1
        val encoder = ThumbnailEncoder { _, maxBytes ->
            seenMax = maxBytes
            thumbBytes
        }
        val result = ThumbnailUploader(original, encoder, storage).upload(request())

        assertEquals(50 * 1024, seenMax)
        assertEquals("spaces/s/originals/m.thumb.webp", result.thumbnailKey)
        assertArrayEquals(thumbBytes, result.thumbnailBytes)
        assertArrayEquals(thumbBytes, storage.objects["spaces/s/originals/m.thumb.webp"])
        assertEquals("hash", result.sha256)
        assertEquals("spaces/s/originals/m", result.storageKey)
    }

    @Test
    fun thumbnailUploader_handlesNullOversizedOrFailingEncoder() {
        val storage = InMemoryMediaStorage()
        val original = MediaUploader { req ->
            MediaUploadResult(mediaId = req.mediaId, storageKey = "orig", sizeBytes = req.bytes.size.toLong())
        }
        val cases = listOf<ThumbnailEncoder>(
            ThumbnailEncoder { _, _ -> null },
            ThumbnailEncoder { _, _ -> ByteArray(50 * 1024 + 1) },
            ThumbnailEncoder { _, _ -> throw IllegalStateException("decode failure") },
            ThumbnailEncoder { _, _ -> ByteArray(0) },
        )
        for (encoder in cases) {
            val result = ThumbnailUploader(original, encoder, storage, maxThumbnailBytes = 50 * 1024).upload(request())
            assertEquals("orig", result.storageKey)
            assertNull(result.thumbnailKey)
            assertNull(result.thumbnailBytes)
        }
        assertTrue(storage.uploadCalls.isEmpty())
    }

    @Test
    fun thumbnailUploader_thumbnailUploadFailureKeepsOriginalResult() {
        val storage = InMemoryMediaStorage().apply {
            failUploadsForKey = { it.endsWith(".thumb.webp") }
        }
        val original = MediaUploader { req ->
            MediaUploadResult(mediaId = req.mediaId, storageKey = "orig", sizeBytes = req.bytes.size.toLong(), sha256 = "hash")
        }
        val encoder = ThumbnailEncoder { _, _ -> "thumb".toByteArray() }
        val result = ThumbnailUploader(original, encoder, storage).upload(request())
        assertEquals("orig", result.storageKey)
        assertEquals("hash", result.sha256)
        assertNull(result.thumbnailKey)
        assertNull(result.thumbnailBytes)
    }

    @Test
    fun pipeline_composesThumbnailExifChecksumRawInOrder() {
        val storage = InMemoryMediaStorage()
        val events = mutableListOf<String>()
        val recordingStorage = object : MediaStorage by storage {
            override fun upload(key: String, bytes: ByteArray): String {
                events += if (key.endsWith(".thumb.webp")) "upload-thumb" else "upload-original"
                return storage.upload(key, bytes)
            }
        }
        val exifReader = ExifReader {
            events += "exif"
            mapOf("DateTimeOriginal" to "2024:05:17 14:23:45")
        }
        val encoder = ThumbnailEncoder { _, _ ->
            events += "encode"
            "webp".toByteArray()
        }
        val pipeline = UploadPipeline.build(recordingStorage, exifReader, encoder)
        val bytes = "original-jpeg-bytes".toByteArray()
        val result = pipeline.upload(request(mediaId = "m-1", bytes = bytes))

        assertEquals(
            listOf("exif", "upload-original", "encode", "upload-thumb"),
            events,
        )
        assertEquals("spaces/space-1/originals/m-1", result.storageKey)
        assertEquals("spaces/space-1/originals/m-1.thumb.webp", result.thumbnailKey)
        assertArrayEquals(bytes, storage.objects[result.storageKey])
        assertArrayEquals("webp".toByteArray(), storage.objects[result.thumbnailKey!!])
        assertArrayEquals("original-jpeg-bytes".toByteArray(), storage.objects["spaces/space-1/originals/m-1"])
        assertEquals(Hashing.sha256Hex(bytes), result.sha256)
        assertEquals("2024:05:17 14:23:45", result.exif["DateTimeOriginal"])
        assertNotNull(result.thumbnailBytes)
    }

    @Test
    fun pipeline_doesNotRetryWhenUploadFails() {
        val storage = InMemoryMediaStorage()
        var uploadAttempts = 0
        val failingStorage = object : MediaStorage by storage {
            override fun upload(key: String, bytes: ByteArray): String {
                uploadAttempts++
                throw IllegalStateException("network down")
            }
        }
        val pipeline = UploadPipeline.build(
            storage = failingStorage,
            exifReader = ExifReader { emptyMap() },
            thumbnailEncoder = ThumbnailEncoder { _, _ -> "thumb".toByteArray() },
        )
        assertThrows(IllegalStateException::class.java) { pipeline.upload(request()) }
        assertEquals("decorator zincirinde retry olmamalı; retry yalnızca WorkManager'da", 1, uploadAttempts)
    }

    @Test
    fun pipeline_sameMediaIdTwiceIsIdempotent() {
        val storage = InMemoryMediaStorage()
        val pipeline = UploadPipeline.build(
            storage = storage,
            exifReader = ExifReader { emptyMap() },
            thumbnailEncoder = ThumbnailEncoder { _, _ -> "thumb".toByteArray() },
        )
        val a = pipeline.upload(request(mediaId = "same-id", bytes = "photo".toByteArray()))
        val b = pipeline.upload(request(mediaId = "same-id", bytes = "photo".toByteArray()))
        assertEquals(a.storageKey, b.storageKey)
        assertEquals(a.thumbnailKey, b.thumbnailKey)
        assertEquals("orijinal + thumbnail; çift kayıt yok", 2, storage.objects.size)
    }

    @Test
    fun androidEncoder_sampleSizeIsPowerOfTwo() {
        assertEquals(1, AndroidWebpThumbnailEncoder.sampleSize(512, 512, 512))
        assertEquals(2, AndroidWebpThumbnailEncoder.sampleSize(1024, 768, 512))
        assertEquals(4, AndroidWebpThumbnailEncoder.sampleSize(2048, 1536, 512))
        assertEquals(1, AndroidWebpThumbnailEncoder.sampleSize(300, 200, 512))
    }
}
