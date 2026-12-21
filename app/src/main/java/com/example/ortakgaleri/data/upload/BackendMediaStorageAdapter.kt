package com.example.ortakgaleri.data.upload

import com.example.ortakgaleri.data.backend.MediaKey
import com.example.ortakgaleri.data.backend.MediaStorage as BackendMediaStorage
import com.example.ortakgaleri.domain.port.MediaStorage
import kotlinx.coroutines.runBlocking

/**
 * Köprü adaptörü: `data/backend` ailesinin suspend [BackendMediaStorage] arayüzünü domain'in
 * senkron [MediaStorage] portuna bağlar. Böylece yükleme dekoratör hattı ([RawUploader],
 * [ThumbnailUploader]) ve [com.example.ortakgaleri.data.proxy.OriginalMediaProxy] gerçek
 * `InMemoryBackendFactory` / `LocalDiskBackendFactory` depolamasıyla çalışabilir.
 *
 * Anahtar eşlemesi: `RawUploader`'ın ürettiği `spaces/<spaceId>/originals/<mediaId>` biçimi
 * backend'in `MediaKey(spaceId, mediaId)` tipine çevrilir; thumbnail anahtarı
 * `.../originals/<mediaId>.thumb.webp` aynı `spaceId` altında `mediaId.thumb.webp` olur.
 *
 * Not: Domain portu senkron olduğundan çağrılar `runBlocking` ile köprülenir; bu adaptörü
 * çağıran üst katman (WorkManager işçisi / arka plan dispatcher'ı) ana thread dışında
 * çalıştırmalıdır.
 */
class BackendMediaStorageAdapter(
    private val backend: BackendMediaStorage,
) : MediaStorage {

    override fun upload(key: String, bytes: ByteArray): String {
        val mediaKey = toMediaKey(key)
        runBlocking {
            backend.put(
                key = mediaKey,
                bytes = bytes,
                contentType = guessContentType(key),
                expiresAt = null,
            )
        }
        return key
    }

    override fun download(key: String): ByteArray =
        runBlocking { backend.get(toMediaKey(key)) }

    override fun delete(key: String) {
        runBlocking { backend.delete(toMediaKey(key)) }
    }

    override fun exists(key: String): Boolean =
        runBlocking { backend.exists(toMediaKey(key)) }

    companion object {
        private const val SPACES_PREFIX = "spaces/"
        private const val ORIGINALS_SEGMENT = "originals/"

        /**
         * `spaces/<spaceId>/originals/<mediaId>[.thumb.webp]` → `MediaKey(spaceId, <mediaId>...)`.
         * Diğer anahtarlar ilk `/` üzerinden bölünür; `/` yoksa boş space ile tek mediaId olur.
         */
        fun toMediaKey(key: String): MediaKey {
            if (key.startsWith(SPACES_PREFIX)) {
                val rest = key.removePrefix(SPACES_PREFIX)
                val slash = rest.indexOf('/')
                if (slash > 0) {
                    val spaceId = rest.substring(0, slash)
                    val tail = rest.substring(slash + 1)
                    val mediaId = tail.removePrefix(ORIGINALS_SEGMENT).ifEmpty { tail }
                    return MediaKey(spaceId, mediaId)
                }
            }
            val slash = key.indexOf('/')
            return if (slash > 0) {
                MediaKey(key.substring(0, slash), key.substring(slash + 1))
            } else {
                MediaKey("", key)
            }
        }

        fun guessContentType(key: String): String = when {
            key.endsWith(".webp", ignoreCase = true) -> "image/webp"
            key.endsWith(".heic", ignoreCase = true) -> "image/heic"
            key.endsWith(".heif", ignoreCase = true) -> "image/heif"
            key.endsWith(".png", ignoreCase = true) -> "image/png"
            else -> "image/jpeg"
        }
    }
}
