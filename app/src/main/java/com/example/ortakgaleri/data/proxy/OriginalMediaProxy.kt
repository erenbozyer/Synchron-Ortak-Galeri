package com.example.ortakgaleri.data.proxy

import com.example.ortakgaleri.data.local.MediaCacheDao
import com.example.ortakgaleri.data.local.MediaCacheEntity
import com.example.ortakgaleri.data.local.PartFileStore
import com.example.ortakgaleri.data.upload.Hashing
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.port.MediaStorage
import java.io.File
import java.io.IOException

/**
 * **Virtual + Caching Proxy** — orijinal medyaya yalnızca istendiğinde erişir.
 *
 * Tasarım (F5):
 * - Galeri/liste önce [thumbnail] çağırır: küçük WebP önizleme (uzakta `thumbnailKey`)
 *   indirilir ve yerel önbelleğe yazılır; **orijinal asla tetiklenmez**.
 * - Tam ekran / "orijinali indir" [original] çağırır: orijinal baytlar uzak depodan
 *   indirilir, SHA-256 doğrulanır (beklenen hash varsa) ve önbelleğe alınır.
 * - İndirme `<hedef>.part` dosyasına yapılır, tamamlanınca atomik olarak yeniden adlandırılır
 *   ([PartFileStore]). İptal/hata `.part` dosyasını siler; bayat `.part` dosyaları
 *   [cleanupStaleParts] ile temizlenir.
 * - Önbellek meta verisi `data/local` Room (`MediaCacheDao`) içinde, dosyalar [cacheRoot]
 *   altında (`thumbnails/`, `originals/`) tutulur. Önbellek hit'inde SHA-256 doğrulanır;
 *   bozuk/bayat kopya atılır ve yeniden indirilir.
 *
 * Bu sınıf bir *temsilci*dir: çağıran taraf orijinalin nereden/nasıl geldiğini bilmez.
 */
class OriginalMediaProxy(
    private val storage: MediaStorage,
    private val mediaCacheDao: MediaCacheDao,
    private val clock: Clock,
    cacheRoot: File,
) {

    private val rootDir: File = cacheRoot
    private val partFileStore = PartFileStore(rootDir)
    private val thumbnailDir = File(rootDir, "thumbnails")
    private val originalDir = File(rootDir, "originals")

    /**
     * Önizleme: önce yerel thumbnail önbelleği; yoksa uzaktaki `thumbnailKey`'i indirir.
     * Uzakta thumbnail yoksa veya indirilemezse `null` döner (çağıran placeholder gösterir).
     * Orijinali ASLA indirmez.
     */
    suspend fun thumbnail(media: MediaItem): ByteArray? {
        val row = mediaCacheDao.byId(media.id)
        row?.thumbnailLocalPath?.let { path ->
            val cached = File(path)
            if (cached.isFile) {
                val cachedBytes = runCatching { cached.readBytes() }.getOrNull()
                if (cachedBytes != null) return cachedBytes
            }
        }

        val remoteKey = row?.thumbnailRemoteKey ?: media.thumbnailKey ?: return null
        val bytes = try {
            storage.download(remoteKey)
        } catch (_: Throwable) {
            return null
        }

        ensureRow(media, row)
        val target = File(thumbnailDir, safeName(media.id) + ".webp")
        val part = partFileStore.begin(target)
        try {
            partFileStore.openPartOutput(part).use { it.write(bytes) }
            val committed = partFileStore.commit(part, target)
            mediaCacheDao.setThumbnail(
                mediaId = media.id,
                localPath = committed.absolutePath,
                remoteKey = remoteKey,
                updatedAtEpochMs = clock.now().toEpochMilli(),
            )
        } catch (t: Throwable) {
            partFileStore.abort(part)
            throw t
        }
        return bytes
    }

    /**
     * Orijinal baytlar (istek üzerine). Yerel önbellekte geçerli (SHA-256 uyumlu) kopya varsa
     * oradan döner; yoksa uzak depodan indirir, bütünlüğü doğrular, önbelleğe yazar.
     * [MediaStorage.download] hatalarını ve SHA-256 uyuşmazlığını yukarı fırlatır.
     */
    suspend fun original(media: MediaItem): ByteArray {
        val expectedSha = media.sha256 ?: mediaCacheDao.byId(media.id)?.sha256?.takeIf { it.isNotEmpty() }
        val row = mediaCacheDao.byId(media.id)

        row?.originalLocalPath?.let { path ->
            val cached = File(path)
            if (cached.isFile) {
                val cachedBytes = runCatching { cached.readBytes() }.getOrNull()
                if (cachedBytes != null) {
                    val actual = Hashing.sha256Hex(cachedBytes)
                    val expected = expectedSha ?: row.originalCachedSha256
                    if (expected == null || actual == expected) return cachedBytes
                }
                // Bozuk/bayat kopya: at ve yeniden indir.
                cached.delete()
                mediaCacheDao.evictOriginal(media.id, clock.now().toEpochMilli())
            }
        }

        val bytes = storage.download(media.storageKey)
        val actualSha = Hashing.sha256Hex(bytes)
        if (expectedSha != null && actualSha != expectedSha) {
            throw MediaIntegrityException(
                mediaId = media.id,
                expectedSha256 = expectedSha,
                actualSha256 = actualSha,
            )
        }

        ensureRow(media, row)
        val target = File(originalDir, safeName(media.id))
        val part = partFileStore.begin(target)
        try {
            partFileStore.openPartOutput(part).use { it.write(bytes) }
            val committed = partFileStore.commit(part, target)
            val nowMs = clock.now().toEpochMilli()
            mediaCacheDao.setOriginalCached(
                mediaId = media.id,
                localPath = committed.absolutePath,
                sha256 = actualSha,
                cachedAtEpochMs = nowMs,
                updatedAtEpochMs = nowMs,
            )
        } catch (t: Throwable) {
            partFileStore.abort(part)
            throw t
        }
        return bytes
    }

    /**
     * Orijinali bir hedef dosyaya (ör. dışa aktarma/galeriye yazma öncesi geçici dosya)
     * `.part` + atomik yeniden adlandırma ile yazar; hedef dosyayı döner.
     */
    suspend fun originalToFile(media: MediaItem, targetFile: File): File {
        val bytes = original(media)
        val parent = targetFile.absoluteFile.parentFile ?: rootDir
        val targetPartStore = PartFileStore(parent)
        val part = targetPartStore.begin(targetFile)
        try {
            targetPartStore.openPartOutput(part).use { it.write(bytes) }
            return targetPartStore.commit(part, targetFile)
        } catch (t: Throwable) {
            targetPartStore.abort(part)
            throw t
        }
    }

    /** Yerel önbellekteki orijinal dosya (varsa). */
    suspend fun cachedOriginalFile(mediaId: String): File? =
        mediaCacheDao.byId(mediaId)?.originalLocalPath?.let { File(it) }?.takeIf { it.isFile }

    /** Yerel önbellekteki thumbnail dosyası (varsa). */
    suspend fun cachedThumbnailFile(mediaId: String): File? =
        mediaCacheDao.byId(mediaId)?.thumbnailLocalPath?.let { File(it) }?.takeIf { it.isFile }

    /** Orijinal kopyasını önbellekten siler (uzak nesne silinmez). */
    suspend fun evictOriginal(mediaId: String) {
        val row = mediaCacheDao.byId(mediaId) ?: return
        row.originalLocalPath?.let { runCatching { File(it).delete() } }
        mediaCacheDao.evictOriginal(mediaId, clock.now().toEpochMilli())
    }

    /** Thumbnail kopyasını önbellekten siler. */
    suspend fun evictThumbnail(mediaId: String) {
        val row = mediaCacheDao.byId(mediaId) ?: return
        row.thumbnailLocalPath?.let { runCatching { File(it).delete() } }
        mediaCacheDao.evictThumbnail(mediaId, clock.now().toEpochMilli())
    }

    /** Uygulama açılışında / iptal sonrası bayat `*.part` dosyalarını temizler. */
    fun cleanupStaleParts(olderThanEpochMs: Long? = null): Int =
        partFileStore.cleanupStale(olderThanEpochMs)

    private suspend fun ensureRow(media: MediaItem, existing: MediaCacheEntity?): MediaCacheEntity {
        if (existing != null) return existing
        val nowMs = clock.now().toEpochMilli()
        val entity = MediaCacheEntity(
            mediaId = media.id,
            folderId = media.spaceId ?: "",
            displayName = media.name,
            mimeType = media.mimeType,
            sizeBytes = media.sizeBytes,
            sha256 = media.sha256 ?: "",
            uploadedAtEpochMs = media.uploadedAt.toEpochMilli(),
            remoteKey = media.storageKey.ifEmpty { media.id },
            thumbnailRemoteKey = media.thumbnailKey,
            updatedAtEpochMs = nowMs,
        )
        mediaCacheDao.insertIgnore(entity)
        return mediaCacheDao.byId(media.id) ?: entity
    }

    /** Dosya adı güvenliği: yol ayırıcı/`..` engellenir, kısa deterministik hash eklenir. */
    private fun safeName(mediaId: String): String {
        val cleaned = mediaId.replace(UNSAFE_CHARS, "_").trim('.').take(64).ifEmpty { "media" }
        val suffix = Hashing.sha256Hex(mediaId.toByteArray()).take(8)
        return "$cleaned-$suffix"
    }

    class MediaIntegrityException(
        val mediaId: String,
        val expectedSha256: String,
        val actualSha256: String,
    ) : IOException(
        "Orijinal bütünlük hatası: mediaId=$mediaId beklenen=$expectedSha256 gelen=$actualSha256",
    )

    companion object {
        private val UNSAFE_CHARS = Regex("[^A-Za-z0-9_-]")
    }
}
