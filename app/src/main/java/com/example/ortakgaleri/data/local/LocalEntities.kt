package com.example.ortakgaleri.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Yerel medya önbelleği kaydı.
 *
 * Tek doğru kaynak repository'dir; bu tablo yalnızca çevrimdışı önizleme/orijinal önbelleği ve
 * yükleme sonrası meta veriyi tutar. Zamanlar `Long` epoch milisaniyedir; zamanın kendisi her
 * zaman domain `Clock` portundan gelir (bu paket saat okumaz).
 */
@Entity(
    tableName = "media_cache",
    indices = [
        Index(value = ["folderId"]),
        Index(value = ["sha256"]),
    ],
)
data class MediaCacheEntity(
    @PrimaryKey val mediaId: String,
    val folderId: String,
    val displayName: String?,
    val mimeType: String,
    val sizeBytes: Long,
    /** Orijinal dosyanın SHA-256'sı (64 küçük harf hex). */
    val sha256: String,
    /** Ham EXIF'in JSON gösterimi; yükleme sırasında `ExifReader` ile okunur. */
    val exifJson: String? = null,
    val dateTakenEpochMs: Long? = null,
    val uploadedAtEpochMs: Long,
    /** `StoragePolicy.expiresAt(uploadedAt, space)` sonucu; null = hiç silinmez. */
    val expiresAtEpochMs: Long? = null,
    /** Uzak depolamadaki anahtar (backend sözleşmesi); genelde mediaId. */
    val remoteKey: String = mediaId,
    val thumbnailRemoteKey: String? = null,
    /** İndirilmiş/üretilmiş thumbnail dosyasının yerel yolu (varsa). */
    val thumbnailLocalPath: String? = null,
    /** İndirilmiş orijinal dosyanın yerel yolu (yoksa yalnızca uzakta). */
    val originalLocalPath: String? = null,
    /** Yerel orijinal kopyanın doğrulandığı SHA-256. */
    val originalCachedSha256: String? = null,
    val originalCachedAtEpochMs: Long? = null,
    /** Sunucu/backend revizyonu veya son güncelleme zamanı (varsa). */
    val updatedAtEpochMs: Long,
)

/**
 * İstemci üretimli `media_id` + SHA-256 idempotency defteri.
 *
 * `mediaId` yükleme başlamadan ÖNCE buraya yazılır (UUID); aynı komut/worker tekrar çalışsa bile
 * aynı `mediaId` kullanılır ve backend `upsert` yapar. Aynı `mediaId` farklı SHA-256 ile
 * gelirse bu bir çakışmadır ve reddedilmelidir. Aynı klasörde aynı SHA-256 ikinci kez
 * yüklenmek istenirse `findByFolderAndSha256` ile tespit edilebilir.
 */
@Entity(
    tableName = "upload_records",
    indices = [
        Index(value = ["folderId", "sha256"]),
        Index(value = ["state"]),
    ],
)
data class UploadRecordEntity(
    @PrimaryKey val mediaId: String,
    val folderId: String,
    val displayName: String?,
    val mimeType: String,
    val sizeBytes: Long,
    /** Orijinal baytların SHA-256'sı; hesaplanmadan önce null olabilir (niyet kaydı). */
    val sha256: String? = null,
    /** PENDING, UPLOADED, FAILED */
    val state: String = STATE_PENDING,
    val remoteKey: String? = null,
    /** Backend'in sakladığı SHA-256 (yükleme sonrası doğrulama). */
    val storedSha256: String? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val lastError: String? = null,
) {
    companion object {
        const val STATE_PENDING = "PENDING"
        const val STATE_UPLOADED = "UPLOADED"
        const val STATE_FAILED = "FAILED"
    }
}

/**
 * Kalıcı komut kaydı (Command kuyruğu, esnek faz + G1.3 mini kontrolü).
 *
 * `payloadJson`, `CommandFactory`'nin kayıttan komutu yeniden üretmesi için domain'in
 * serileştirdiği veridir; bu paket içeriğini yorumlamaz, yalnızca saklar.
 */
@Entity(
    tableName = "commands",
    indices = [
        Index(value = ["state"]),
        Index(value = ["scheduledAtEpochMs"]),
    ],
)
data class CommandRecordEntity(
    @PrimaryKey val id: String,
    val type: String,
    val payloadJson: String,
    val mediaId: String? = null,
    /** kayıt/uygulama katmanı sabiti: PENDING, RUNNING, COMPLETED, FAILED, CANCELLED */
    val state: String = STATE_PENDING,
    val attemptCount: Int = 0,
    val scheduledAtEpochMs: Long? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val lastError: String? = null,
    /** WorkManager unique work adı/id eşlemesi (varsa). */
    val workId: String? = null,
) {
    companion object {
        const val STATE_PENDING = "PENDING"
        const val STATE_RUNNING = "RUNNING"
        const val STATE_COMPLETED = "COMPLETED"
        const val STATE_FAILED = "FAILED"
        const val STATE_CANCELLED = "CANCELLED"
    }
}
