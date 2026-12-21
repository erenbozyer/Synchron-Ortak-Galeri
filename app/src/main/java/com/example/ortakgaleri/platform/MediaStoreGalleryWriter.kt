package com.example.ortakgaleri.platform

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.port.GalleryWriteResult as DomainGalleryWriteResult
import com.example.ortakgaleri.domain.port.GalleryWriter
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Orijinal fotoğraf baytlarını `MediaStore` üzerinden cihaz galerisine yazan platform adaptörü.
 *
 * Domain portu [GalleryWriter]'ı doğrudan uygular: `write(media, bytes, exif)` çağrısı
 * `DATE_TAKEN`'i EXIF `DateTimeOriginal`'den (yoksa `media.uploadedAt`, o da yoksa `Clock`)
 * türetir ve orijinal baytları yeniden kodlamadan galeriye yazar.
 *
 * Davranış:
 * - `Pictures/OrtakGaleri` (varsayılan `RELATIVE_PATH`) altına `DISPLAY_NAME` + `MIME_TYPE` ile
 *   iki adımlı yazım: `IS_PENDING=1` → baytlar `openOutputStream` ile ham yazılır →
 *   `IS_PENDING=0`. Hata olursa yarım kayıt `delete` edilir.
 * - `DATE_TAKEN` orijinal çekim zamanını (epoch ms) alır; verilmezse `Clock` anı kullanılır.
 *   Böylece galeri doğru gün/saatte gruplar (spike S1-c1..c2 cihazda doğrulanacak).
 * - Baytlar dönüştürülmeden yazılır; `verifyReadBack=true` ise geri okunup SHA-256 ve boyut
 *   karşılaştırılır. Eşitsizlikte kayıt silinir ve [GalleryIntegrityException] atılır
 *   (ör. MediaStore HEIC transcode ederse — spike S1-b4/c6).
 *
 * Spike S1 (T1b.1) gerçek cihazda çalıştırılmadı; davranış `docs/spikes/mediastore.md` §3'te
 * "Bekliyor" durumundadır. Bu sınıf saf Android API'lerini kullanır, domain mantığı içermez.
 */
class MediaStoreGalleryWriter(
    private val contentResolver: ContentResolver,
    private val clock: Clock,
    private val relativePath: String = "${Environment.DIRECTORY_PICTURES}/OrtakGaleri",
    private val verifyReadBack: Boolean = true,
) : GalleryWriter {

    data class GalleryWriteRequest(
        val displayName: String,
        val mimeType: String,
        val bytes: ByteArray,
        /** EXIF DateTimeOriginal'den epoch ms (yoksa null → `Clock.now()` kullanılır). */
        val dateTaken: Instant? = null,
    )

    data class GalleryWriteResult(
        val uri: Uri,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val sha256: String,
        val dateTakenEpochMs: Long,
    )

    class GalleryIntegrityException(message: String) : IOException(message)

    /**
     * Domain [GalleryWriter] sözleşmesi. [exif] içindeki `DateTimeOriginal` (yoksa
     * `DateTimeDigitized`/`DateTime`) `DATE_TAKEN` olarak kullanılır; EXIF tarihi yoksa
     * [MediaItem.uploadedAt], o da `Instant.EPOCH` ise `Clock.now()` devreye girer.
     *
     * Dönen [DomainGalleryWriteResult.uri] platform `content://` URI'sinin string hâlidir;
     * çağıran taraf galeriye yazıldığını bu sonuçla anlar.
     */
    override fun write(
        media: MediaItem,
        bytes: ByteArray,
        exif: Map<String, String>,
    ): DomainGalleryWriteResult {
        val result = writeOriginal(
            GalleryWriteRequest(
                displayName = media.name,
                mimeType = media.mimeType,
                bytes = bytes,
                dateTaken = dateTakenFromExif(exif) ?: media.uploadedAt.takeIf { it != Instant.EPOCH },
            ),
        )
        return DomainGalleryWriteResult(
            uri = result.uri.toString(),
            sizeBytes = result.sizeBytes,
            sha256 = result.sha256,
        )
    }

    fun writeOriginal(request: GalleryWriteRequest): GalleryWriteResult {
        val resolver = contentResolver
        val normalizedName = ensureExtension(request.displayName, request.mimeType)
        val now = clock.now()
        val dateTakenMs = (request.dateTaken ?: now).toEpochMilli()
        val expectedSha = sha256Hex(request.bytes)

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, normalizedName)
            put(MediaStore.Images.Media.MIME_TYPE, request.mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Images.Media.DATE_TAKEN, dateTakenMs)
            put(MediaStore.Images.Media.DATE_ADDED, now.epochSecond)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val collection = imagesCollectionUri()
        val uri = resolver.insert(collection, values)
            ?: throw IOException("MediaStore insert null döndürdü (mime=${request.mimeType})")

        try {
            val out = resolver.openOutputStream(uri, "w")
                ?: throw IOException("openOutputStream null: $uri")
            out.use { it.write(request.bytes) }

            val publish = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(uri, publish, null, null)

            if (verifyReadBack) {
                val readBackSha = sha256OfUri(resolver, uri)
                    ?: throw GalleryIntegrityException("Geri okuma başarısız: $uri")
                val readBackSize = resolver.query(
                    uri,
                    arrayOf(MediaStore.Images.Media.SIZE),
                    null, null, null,
                )?.use { c -> if (c.moveToFirst()) c.getLong(0) else -1L } ?: -1L
                if (readBackSha != expectedSha) {
                    throw GalleryIntegrityException(
                        "SHA-256 uyuşmazlığı: beklenen=$expectedSha galeri=$readBackSha uri=$uri",
                    )
                }
                if (readBackSize >= 0 && readBackSize != request.bytes.size.toLong()) {
                    throw GalleryIntegrityException(
                        "Boyut uyuşmazlığı: beklenen=${request.bytes.size} galeri=$readBackSize uri=$uri",
                    )
                }
            }

            return GalleryWriteResult(
                uri = uri,
                displayName = normalizedName,
                mimeType = request.mimeType,
                sizeBytes = request.bytes.size.toLong(),
                sha256 = expectedSha,
                dateTakenEpochMs = dateTakenMs,
            )
        } catch (t: Throwable) {
            // Yarım/bozuk kayıt bırakma.
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    private fun imagesCollectionUri(): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

    private fun sha256OfUri(resolver: ContentResolver, uri: Uri): String? {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val stream = try {
            resolver.openInputStream(uri)
        } catch (_: Throwable) {
            null
        } ?: return null
        stream.use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val ALBUM_NAME = "OrtakGaleri"
        private val EXIF_DATE_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.US)

        /**
         * EXIF `DateTimeOriginal` (yerel duvar saati) → [Instant]. Etiket yoksa veya biçim
         * bozuksa `null` döner; çağıran `media.uploadedAt`/`Clock` ile geri düşer.
         *
         * EXIF saat dilimi taşımadığı için [zone] varsayılan olarak cihazın saat dilimidir.
         * Saf yardımcıdır; Android API'si kullanmaz, JVM'de test edilebilir.
         */
        fun dateTakenFromExif(
            exif: Map<String, String>,
            zone: ZoneId = ZoneId.systemDefault(),
        ): Instant? {
            val raw = exif["DateTimeOriginal"]
                ?: exif["DateTimeDigitized"]
                ?: exif["DateTime"]
                ?: return null
            return runCatching {
                LocalDateTime.parse(raw.trim(), EXIF_DATE_FORMATTER).atZone(zone).toInstant()
            }.getOrNull()
        }

        /** Uzantı yoksa MIME'a göre ekler; yol ayırıcılarını temizler. */
        fun ensureExtension(displayName: String, mimeType: String): String {
            val base = displayName.substringAfterLast('/').substringAfterLast('\\').ifBlank { "photo" }
            val hasExtension = File(base).extension.isNotEmpty()
            if (hasExtension) return base
            val ext = when (mimeType.lowercase()) {
                "image/jpeg", "image/jpg" -> "jpg"
                "image/heic" -> "heic"
                "image/heif" -> "heif"
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> "bin"
            }
            return "$base.$ext"
        }

        fun sha256Hex(bytes: ByteArray): String =
            java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }

        fun defaultRelativePath(album: String = ALBUM_NAME): String =
            "${Environment.DIRECTORY_PICTURES}/$album"
    }
}
