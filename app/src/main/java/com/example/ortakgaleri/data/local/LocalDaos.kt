package com.example.ortakgaleri.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaCacheDao {

    @Upsert
    suspend fun upsert(entity: MediaCacheEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: MediaCacheEntity): Long

    @Update
    suspend fun update(entity: MediaCacheEntity)

    @Query("SELECT * FROM media_cache WHERE mediaId = :mediaId")
    suspend fun byId(mediaId: String): MediaCacheEntity?

    @Query("SELECT * FROM media_cache WHERE mediaId = :mediaId")
    fun observeById(mediaId: String): Flow<MediaCacheEntity?>

    @Query("SELECT * FROM media_cache WHERE folderId = :folderId ORDER BY dateTakenEpochMs DESC, uploadedAtEpochMs DESC")
    fun observeByFolder(folderId: String): Flow<List<MediaCacheEntity>>

    @Query("SELECT * FROM media_cache WHERE folderId = :folderId ORDER BY dateTakenEpochMs DESC, uploadedAtEpochMs DESC")
    suspend fun byFolder(folderId: String): List<MediaCacheEntity>

    @Query("SELECT * FROM media_cache WHERE sha256 = :sha256")
    suspend fun findBySha256(sha256: String): List<MediaCacheEntity>

    @Query("SELECT * FROM media_cache WHERE originalLocalPath IS NOT NULL")
    suspend fun withCachedOriginals(): List<MediaCacheEntity>

    @Query(
        "UPDATE media_cache SET thumbnailLocalPath = :localPath, thumbnailRemoteKey = COALESCE(:remoteKey, thumbnailRemoteKey), " +
            "updatedAtEpochMs = :updatedAtEpochMs WHERE mediaId = :mediaId",
    )
    suspend fun setThumbnail(mediaId: String, localPath: String, remoteKey: String?, updatedAtEpochMs: Long)

    @Query(
        "UPDATE media_cache SET originalLocalPath = :localPath, originalCachedSha256 = :sha256, " +
            "originalCachedAtEpochMs = :cachedAtEpochMs, updatedAtEpochMs = :updatedAtEpochMs WHERE mediaId = :mediaId",
    )
    suspend fun setOriginalCached(
        mediaId: String,
        localPath: String,
        sha256: String,
        cachedAtEpochMs: Long,
        updatedAtEpochMs: Long,
    )

    @Query(
        "UPDATE media_cache SET originalLocalPath = NULL, originalCachedSha256 = NULL, " +
            "originalCachedAtEpochMs = NULL, updatedAtEpochMs = :updatedAtEpochMs WHERE mediaId = :mediaId",
    )
    suspend fun evictOriginal(mediaId: String, updatedAtEpochMs: Long)

    @Query(
        "UPDATE media_cache SET thumbnailLocalPath = NULL, thumbnailRemoteKey = NULL, " +
            "updatedAtEpochMs = :updatedAtEpochMs WHERE mediaId = :mediaId",
    )
    suspend fun evictThumbnail(mediaId: String, updatedAtEpochMs: Long)

    @Query("DELETE FROM media_cache WHERE mediaId = :mediaId")
    suspend fun delete(mediaId: String)

    @Query("DELETE FROM media_cache WHERE folderId = :folderId")
    suspend fun deleteFolder(folderId: String)
}

@Dao
interface UploadRecordDao {

    /**
     * Yeni niyet kaydı. Aynı `mediaId` zaten varsa sessizce yok sayılır (IGNORE) ve 0 döner;
     * çağıran `byMediaId` ile mevcut kaydı okuyup SHA-256 uyuşmasını kontrol eder.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(record: UploadRecordEntity): Long

    @Update
    suspend fun update(record: UploadRecordEntity)

    @Query("SELECT * FROM upload_records WHERE mediaId = :mediaId")
    suspend fun byMediaId(mediaId: String): UploadRecordEntity?

    @Query("SELECT * FROM upload_records WHERE folderId = :folderId AND sha256 = :sha256 AND state = 'UPLOADED' ORDER BY createdAtEpochMs ASC")
    suspend fun findUploadedByFolderAndSha256(folderId: String, sha256: String): List<UploadRecordEntity>

    @Query("SELECT * FROM upload_records WHERE state = 'PENDING' ORDER BY createdAtEpochMs ASC")
    suspend fun pending(): List<UploadRecordEntity>

    @Query(
        "UPDATE upload_records SET sha256 = :sha256, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE mediaId = :mediaId AND (sha256 IS NULL OR sha256 = :sha256)",
    )
    suspend fun attachChecksum(mediaId: String, sha256: String, updatedAtEpochMs: Long): Int

    @Query(
        "UPDATE upload_records SET state = :state, remoteKey = :remoteKey, storedSha256 = :storedSha256, " +
            "lastError = :lastError, updatedAtEpochMs = :updatedAtEpochMs WHERE mediaId = :mediaId",
    )
    suspend fun markResult(
        mediaId: String,
        state: String,
        remoteKey: String?,
        storedSha256: String?,
        lastError: String?,
        updatedAtEpochMs: Long,
    )

    @Query("DELETE FROM upload_records WHERE mediaId = :mediaId")
    suspend fun delete(mediaId: String)
}

@Dao
interface CommandDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: CommandRecordEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(record: CommandRecordEntity): Long

    @Query("SELECT * FROM commands WHERE id = :id")
    suspend fun byId(id: String): CommandRecordEntity?

    @Query("SELECT * FROM commands WHERE id = :id")
    fun observeById(id: String): Flow<CommandRecordEntity?>

    @Query("SELECT * FROM commands WHERE state IN ('PENDING', 'RUNNING') ORDER BY COALESCE(scheduledAtEpochMs, createdAtEpochMs) ASC")
    suspend fun pending(): List<CommandRecordEntity>

    @Query("SELECT * FROM commands WHERE state IN ('PENDING', 'RUNNING') ORDER BY COALESCE(scheduledAtEpochMs, createdAtEpochMs) ASC")
    fun observePending(): Flow<List<CommandRecordEntity>>

    @Query("SELECT COUNT(*) FROM commands WHERE state IN ('PENDING', 'RUNNING')")
    suspend fun pendingCount(): Int

    @Query(
        "UPDATE commands SET state = 'RUNNING', attemptCount = :attemptCount, updatedAtEpochMs = :updatedAtEpochMs, " +
            "workId = COALESCE(:workId, workId) WHERE id = :id",
    )
    suspend fun markRunning(id: String, attemptCount: Int, workId: String?, updatedAtEpochMs: Long): Int

    @Query(
        "UPDATE commands SET state = :state, attemptCount = :attemptCount, lastError = :lastError, " +
            "updatedAtEpochMs = :updatedAtEpochMs WHERE id = :id",
    )
    suspend fun markFinished(
        id: String,
        state: String,
        attemptCount: Int,
        lastError: String?,
        updatedAtEpochMs: Long,
    ): Int

    @Query("UPDATE commands SET state = 'CANCELLED', updatedAtEpochMs = :updatedAtEpochMs WHERE id = :id")
    suspend fun markCancelled(id: String, updatedAtEpochMs: Long): Int

    @Query("UPDATE commands SET attemptCount = :attemptCount, updatedAtEpochMs = :updatedAtEpochMs WHERE id = :id")
    suspend fun updateAttempt(id: String, attemptCount: Int, updatedAtEpochMs: Long): Int

    @Query("DELETE FROM commands WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM commands WHERE state IN ('COMPLETED', 'FAILED', 'CANCELLED') AND updatedAtEpochMs < :beforeEpochMs")
    suspend fun deleteFinishedBefore(beforeEpochMs: Long): Int
}
