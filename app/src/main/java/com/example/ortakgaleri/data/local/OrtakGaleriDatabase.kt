package com.example.ortakgaleri.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Uygulama yerel veritabanı: medya önbelleği, yükleme idempotency defteri ve kalıcı komut
 * kayıtları. Yalnızca `:app/data/local` içinde tanımlanır; Hilt bağlaması `:app/di`'dedir.
 */
@Database(
    entities = [
        MediaCacheEntity::class,
        UploadRecordEntity::class,
        CommandRecordEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class OrtakGaleriDatabase : RoomDatabase() {
    abstract fun mediaCacheDao(): MediaCacheDao
    abstract fun uploadRecordDao(): UploadRecordDao
    abstract fun commandDao(): CommandDao

    companion object {
        const val NAME = "ortak-galeri.db"
    }
}
