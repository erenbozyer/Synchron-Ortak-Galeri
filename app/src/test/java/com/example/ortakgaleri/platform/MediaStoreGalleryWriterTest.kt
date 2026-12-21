package com.example.ortakgaleri.platform

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * `MediaStoreGalleryWriter`'ın cihazsız doğrulanabilen saf yardımcıları.
 *
 * Gerçek `MediaStore` yazımı (pending → publish, `DATE_TAKEN`, SHA-256 geri okuma, JPEG/HEIC)
 * cihaz gerektirir ve spike S1'de (`docs/spikes/mediastore.md` §3, `spikes/s1-mediastore/`)
 * BEKLİYOR durumundadır; bu JVM testi cihaz davranışını kanıtlamaz.
 */
class MediaStoreGalleryWriterTest {

    @Test
    fun ensureExtension_addsExtensionFromMime() {
        assertEquals("photo.jpg", MediaStoreGalleryWriter.ensureExtension("photo", "image/jpeg"))
        assertEquals("photo.heic", MediaStoreGalleryWriter.ensureExtension("photo", "image/heic"))
        assertEquals("photo.heif", MediaStoreGalleryWriter.ensureExtension("photo", "image/heif"))
        assertEquals("photo.png", MediaStoreGalleryWriter.ensureExtension("photo", "image/png"))
        assertEquals("already.jpg", MediaStoreGalleryWriter.ensureExtension("already.jpg", "image/jpeg"))
        assertEquals("IMG_0001.heic", MediaStoreGalleryWriter.ensureExtension("IMG_0001", "image/heic"))
        assertEquals("photo.bin", MediaStoreGalleryWriter.ensureExtension("  ", "application/x-unknown"))
        assertEquals("photo.jpg", MediaStoreGalleryWriter.ensureExtension("../evil/photo", "image/jpeg"))
    }

    @Test
    fun sha256Hex_matchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            MediaStoreGalleryWriter.sha256Hex("abc".toByteArray()),
        )
    }

    @Test
    fun dateTakenFromExif_parsesLocalDateTimeInGivenZone() {
        assertEquals(
            Instant.parse("2024-05-17T14:23:45Z"),
            MediaStoreGalleryWriter.dateTakenFromExif(
                mapOf("DateTimeOriginal" to "2024:05:17 14:23:45"),
                ZoneOffset.UTC,
            ),
        )
        // DateTimeOriginal yoksa DateTimeDigitized/DateTime sırasıyla denenir.
        assertEquals(
            Instant.parse("2024-05-17T14:23:45Z"),
            MediaStoreGalleryWriter.dateTakenFromExif(
                mapOf("DateTimeDigitized" to "2024:05:17 14:23:45"),
                ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun dateTakenFromExif_returnsNullForMissingOrMalformedValue() {
        assertNull(MediaStoreGalleryWriter.dateTakenFromExif(emptyMap(), ZoneOffset.UTC))
        assertNull(
            MediaStoreGalleryWriter.dateTakenFromExif(
                mapOf("DateTimeOriginal" to "2024-05-17 14:23:45"),
                ZoneOffset.UTC,
            ),
        )
    }
}
