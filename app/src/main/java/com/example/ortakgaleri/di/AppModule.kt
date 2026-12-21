package com.example.ortakgaleri.di

import com.example.ortakgaleri.data.upload.AndroidWebpThumbnailEncoder
import com.example.ortakgaleri.data.upload.ThumbnailEncoder
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.port.ExifReader
import com.example.ortakgaleri.domain.port.IdGenerator
import com.example.ortakgaleri.platform.ExifInterfaceReader
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import java.util.UUID
import javax.inject.Singleton

/**
 * Bindings for the domain ports whose implementations are Android-side adapters
 * (`:app/platform`, `:app/data/upload`). `:domain` itself stays framework-free.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /** Single time source (§4: every time-dependent decision goes through `Clock`). */
    @Provides
    @Singleton
    fun provideClock(): Clock = Clock { Instant.now() }

    /** Client-generated media ids; written to Room before upload for idempotency (§5). */
    @Provides
    @Singleton
    fun provideIdGenerator(): IdGenerator = IdGenerator { UUID.randomUUID().toString() }

    @Provides
    @Singleton
    fun provideExifReader(): ExifReader = ExifInterfaceReader()

    @Provides
    @Singleton
    fun provideThumbnailEncoder(): ThumbnailEncoder = AndroidWebpThumbnailEncoder()
}
