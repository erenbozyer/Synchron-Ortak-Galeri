package com.example.ortakgaleri.data.upload

import com.example.ortakgaleri.domain.port.MediaStorage
import com.example.ortakgaleri.domain.port.MediaUploadResult
import com.example.ortakgaleri.domain.port.MediaUploader
import com.example.ortakgaleri.domain.port.UploadRequest

/**
 * Dekoratör: orijinal yüklendikten sonra ~50 KB WebP thumbnail üretir ve aynı depolamaya
 * türetilmiş anahtarla (`<originalKey>.thumb.webp`) yükler.
 *
 * - Thumbnail üretimi/çözümü başarısız olursa (ör. desteklenmeyen HEIC) orijinal yükleme
 *   yine de başarılı sayılır; `thumbnailKey`/`thumbnailBytes` null kalır.
 * - Thumbnail anahtarı orijinal anahtardan türediği için tekrar çalıştırmada `upsert` olur.
 * - Retry YOKTUR; retry yalnızca WorkManager'dadır.
 */
class ThumbnailUploader(
    private val inner: MediaUploader,
    private val encoder: ThumbnailEncoder,
    private val storage: MediaStorage,
    private val maxThumbnailBytes: Int = DEFAULT_MAX_THUMBNAIL_BYTES,
) : MediaUploader {

    init {
        require(maxThumbnailBytes > 0) { "maxThumbnailBytes must be > 0" }
    }

    override fun upload(request: UploadRequest): MediaUploadResult {
        val original = inner.upload(request)
        val encoded: ByteArray? = try {
            encoder.encode(request.bytes, maxThumbnailBytes)
        } catch (_: Throwable) {
            null
        }
        val thumbnail = encoded?.takeIf { it.isNotEmpty() && it.size <= maxThumbnailBytes }
            ?: return original

        val key = thumbnailKey(original.storageKey)
        val storedKey: String = try {
            storage.upload(key, thumbnail)
        } catch (_: Throwable) {
            return original
        }
        return original.copy(
            thumbnailBytes = thumbnail,
            thumbnailKey = storedKey,
        )
    }

    companion object {
        const val DEFAULT_MAX_THUMBNAIL_BYTES: Int = 50 * 1024

        fun thumbnailKey(originalStorageKey: String): String = "$originalStorageKey.thumb.webp"
    }
}
