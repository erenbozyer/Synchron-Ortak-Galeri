package com.example.ortakgaleri.data.upload

import com.example.ortakgaleri.domain.port.MediaStorage
import com.example.ortakgaleri.domain.port.MediaUploadResult
import com.example.ortakgaleri.domain.port.MediaUploader
import com.example.ortakgaleri.domain.port.UploadRequest

/**
 * Decorator zincirinin çekirdeği (terminal yükleyici).
 *
 * Orijinal baytları DEĞİŞTİRMEDEN [MediaStorage.upload] ile `mediaId` tabanlı anahtara yazar.
 * Anahtar istemci üretimli `mediaId`'den türetildiği için aynı komut birden fazla kez çalışsa
 * bile backend `upsert` yapar; çift kayıt oluşmaz (idempotency).
 */
class RawUploader(
    private val storage: MediaStorage,
) : MediaUploader {

    override fun upload(request: UploadRequest): MediaUploadResult {
        val key = originalKey(request.spaceId, request.mediaId)
        val storedKey = storage.upload(key, request.bytes)
        return MediaUploadResult(
            mediaId = request.mediaId,
            storageKey = storedKey,
            sizeBytes = request.bytes.size.toLong(),
        )
    }

    companion object {
        fun originalKey(spaceId: String, mediaId: String): String =
            "spaces/$spaceId/originals/$mediaId"
    }
}
