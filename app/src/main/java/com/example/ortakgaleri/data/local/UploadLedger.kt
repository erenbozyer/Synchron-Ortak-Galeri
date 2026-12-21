package com.example.ortakgaleri.data.local

import com.example.ortakgaleri.domain.port.Clock
import kotlinx.coroutines.runBlocking

/**
 * `media_id` + SHA-256 tabanlı idempotency defteri için Room DAO'sunun ince senkron sarmalayıcısı.
 *
 * Akış:
 * 1. `mediaId` (UUID) yüklemeden önce [reserve] ile PENDING olarak yazılır.
 * 2. Baytların SHA-256'sı hesaplanınca [attachChecksum] çağrılır. Aynı `mediaId` farklı
 *    SHA-256 ile gelirse [UploadIdempotencyConflictException] atılır (sessizce üzerine yazılmaz).
 * 3. Yükleme başarılıysa [markUploaded], başarısızsa [markFailed].
 * 4. Aynı klasörde aynı SHA-256 zaten yüklüyse [findUploadedSameContent] ile tespit edilebilir.
 *
 * Aynı komut iki kez çalıştırılırsa `mediaId` aynı kalır; backend `upsert` yapar ve tek kayıt
 * oluşur. Bu sınıf kararı vermez, yalnızca kaydı tutarlı tutar.
 */
class UploadLedger(
    private val dao: UploadRecordDao,
    private val clock: Clock,
) {

    data class Reservation(
        val record: UploadRecordEntity,
        /** true: bu çağrı yeni PENDING kayıt oluşturdu; false: mevcut kayıt döndü. */
        val created: Boolean,
    )

    class UploadIdempotencyConflictException(
        val mediaId: String,
        val existingSha256: String,
        val incomingSha256: String,
    ) : IllegalStateException(
        "Idempotency çakışması: mediaId=$mediaId mevcut=$existingSha256 yeni=$incomingSha256",
    )

    fun reserve(
        mediaId: String,
        folderId: String,
        displayName: String?,
        mimeType: String,
        sizeBytes: Long,
    ): Reservation = runBlocking {
        val nowMs = clock.now().toEpochMilli()
        val existing = dao.byMediaId(mediaId)
        if (existing != null) return@runBlocking Reservation(existing, created = false)
        val entity = UploadRecordEntity(
            mediaId = mediaId,
            folderId = folderId,
            displayName = displayName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            createdAtEpochMs = nowMs,
            updatedAtEpochMs = nowMs,
        )
        val rowId = dao.insertIfAbsent(entity)
        val stored = dao.byMediaId(mediaId) ?: entity
        Reservation(stored, created = rowId != -1L)
    }

    fun attachChecksum(mediaId: String, sha256: String): UploadRecordEntity = runBlocking {
        val nowMs = clock.now().toEpochMilli()
        val existing = dao.byMediaId(mediaId)
            ?: throw IllegalStateException("Kayıt yok: önce reserve() çağrılmalı (mediaId=$mediaId)")
        val changed = dao.attachChecksum(mediaId, sha256, nowMs)
        if (changed == 0 && existing.sha256 != null && existing.sha256 != sha256) {
            throw UploadIdempotencyConflictException(mediaId, existing.sha256, sha256)
        }
        dao.byMediaId(mediaId) ?: existing.copy(sha256 = sha256, updatedAtEpochMs = nowMs)
    }

    fun markUploaded(mediaId: String, remoteKey: String, storedSha256: String?): UploadRecordEntity =
        runBlocking {
            val nowMs = clock.now().toEpochMilli()
            dao.markResult(
                mediaId = mediaId,
                state = UploadRecordEntity.STATE_UPLOADED,
                remoteKey = remoteKey,
                storedSha256 = storedSha256,
                lastError = null,
                updatedAtEpochMs = nowMs,
            )
            dao.byMediaId(mediaId)
                ?: throw IllegalStateException("Kayıt yok: mediaId=$mediaId")
        }

    fun markFailed(mediaId: String, error: String): UploadRecordEntity = runBlocking {
        val nowMs = clock.now().toEpochMilli()
        dao.markResult(
            mediaId = mediaId,
            state = UploadRecordEntity.STATE_FAILED,
            remoteKey = null,
            storedSha256 = null,
            lastError = error,
            updatedAtEpochMs = nowMs,
        )
        dao.byMediaId(mediaId) ?: throw IllegalStateException("Kayıt yok: mediaId=$mediaId")
    }

    fun get(mediaId: String): UploadRecordEntity? = runBlocking { dao.byMediaId(mediaId) }

    fun findUploadedSameContent(folderId: String, sha256: String): List<UploadRecordEntity> =
        runBlocking { dao.findUploadedByFolderAndSha256(folderId, sha256) }
}
