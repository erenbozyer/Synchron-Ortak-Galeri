package com.example.ortakgaleri.di

import android.content.Context
import com.example.ortakgaleri.data.backend.AuthService
import com.example.ortakgaleri.data.backend.BackendFactory
import com.example.ortakgaleri.data.backend.MediaStorage
import com.example.ortakgaleri.data.backend.RealtimeChannel
import com.example.ortakgaleri.data.backend.RemoteDataSource
import com.example.ortakgaleri.data.backend.localdisk.LocalDiskBackendFactory
import com.example.ortakgaleri.data.upload.BackendMediaStorageAdapter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/**
 * The single place where the backend family is chosen (Hilt bindings live only in `:app/di`;
 * `:domain` neither knows nor depends on Hilt or on this backend layer).
 *
 * Default family: [LocalDiskBackendFactory] under `filesDir/backend` — the offline demo family.
 * Swapping to `InMemoryBackendFactory` or a future `SupabaseBackendFactory` is a one-line
 * change here; nothing else in the app references a concrete family.
 *
 * The four services are provided from the factory, never constructed directly, so the app always
 * gets a coherent family (Abstract Factory).
 */
@Module
@InstallIn(SingletonComponent::class)
object BackendModule {

    internal const val BACKEND_DIR = "backend"

    /** Binds the Android files-dir provider; tests call [provideBackendFactory] with a fake. */
    @Provides
    @Singleton
    fun provideAppFilesDirProvider(@ApplicationContext context: Context): AppFilesDirProvider =
        AndroidAppFilesDirProvider(context)

    @Provides
    @Singleton
    fun provideBackendFactory(filesDirProvider: AppFilesDirProvider): BackendFactory =
        LocalDiskBackendFactory(File(filesDirProvider.filesDir(), BACKEND_DIR))

    @Provides
    @Singleton
    fun provideAuthService(factory: BackendFactory): AuthService = factory.auth()

    @Provides
    @Singleton
    fun provideMediaStorage(factory: BackendFactory): MediaStorage = factory.storage()

    @Provides
    @Singleton
    fun provideRealtimeChannel(factory: BackendFactory): RealtimeChannel = factory.realtime()

    @Provides
    @Singleton
    fun provideRemoteDataSource(factory: BackendFactory): RemoteDataSource = factory.remote()

    /**
     * Domain-facing storage port. The domain port is synchronous and keyed by flat strings
     * (`spaces/<spaceId>/originals/<mediaId>`), the backend family API is suspend and keyed by
     * [com.example.ortakgaleri.data.backend.MediaKey]; the adapter (Adapter pattern) bridges them.
     * Callers must invoke it off the main thread.
     */
    @Provides
    @Singleton
    fun provideDomainMediaStorage(backend: MediaStorage): com.example.ortakgaleri.domain.port.MediaStorage =
        BackendMediaStorageAdapter(backend)
}
