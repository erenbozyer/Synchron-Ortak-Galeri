package com.example.ortakgaleri.data.upload

import com.example.ortakgaleri.domain.port.MediaUploadResult
import com.example.ortakgaleri.domain.port.MediaUploader
import com.example.ortakgaleri.domain.port.UploadRequest

/**
 * Dekoratör: orijinal baytların SHA-256'sını hesaplar ve sonuca ekler.
 *
 * Hash, backend'e yükleme sonucuyla birlikte `MediaItem.sha256` alanına yazılır; indirme
 * doğrulamasında (galeri yazımı/spike S1-b) ve idempotency kontrolünde kullanılır.
 * Bu sınıf retry YAPMAZ; retry yalnızca WorkManager'dadır.
 */
class ChecksumUploader(
    private val inner: MediaUploader,
) : MediaUploader {

    override fun upload(request: UploadRequest): MediaUploadResult {
        val sha256 = Hashing.sha256Hex(request.bytes)
        val result = inner.upload(request)
        return result.copy(sha256 = sha256)
    }
}
