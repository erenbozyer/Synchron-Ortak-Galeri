package com.example.ortakgaleri.di

import android.content.Context
import androidx.room.Room
import com.example.ortakgaleri.data.local.CommandDao
import com.example.ortakgaleri.data.local.MediaCacheDao
import com.example.ortakgaleri.data.local.OrtakGaleriDatabase
import com.example.ortakgaleri.data.local.UploadRecordDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Room is the cache + persistent command store (§3); bindings stay in `:app/di`. */
@Module
@InstallIn(SingletonComponent::class)
object RoomModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): OrtakGaleriDatabase =
        Room.databaseBuilder(context, OrtakGaleriDatabase::class.java, OrtakGaleriDatabase.NAME)
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideMediaCacheDao(database: OrtakGaleriDatabase): MediaCacheDao = database.mediaCacheDao()

    @Provides
    fun provideUploadRecordDao(database: OrtakGaleriDatabase): UploadRecordDao = database.uploadRecordDao()

    @Provides
    fun provideCommandDao(database: OrtakGaleriDatabase): CommandDao = database.commandDao()
}
