package com.example.ortakgaleri.data.repository

import android.content.Context
import com.example.ortakgaleri.data.backend.MediaStorage as BackendMediaStorage
import com.example.ortakgaleri.data.backend.RealtimeChannel
import com.example.ortakgaleri.data.backend.RemoteDataSource
import com.example.ortakgaleri.data.proxy.OriginalMediaProxy
import com.example.ortakgaleri.data.upload.ThumbnailEncoder
import com.example.ortakgaleri.data.upload.UploadPipeline
import com.example.ortakgaleri.domain.observer.FolderChannel
import com.example.ortakgaleri.domain.observer.FolderEvent
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.port.EventNotifier
import com.example.ortakgaleri.domain.port.ExifReader
import com.example.ortakgaleri.domain.port.GalleryWriter
import com.example.ortakgaleri.domain.port.IdGenerator
import com.example.ortakgaleri.domain.port.InviteCodeGenerator
import com.example.ortakgaleri.domain.port.MediaStorage as DomainMediaStorage
import com.example.ortakgaleri.domain.port.MediaUploader
import com.example.ortakgaleri.domain.port.RealtimePublisher
import com.example.ortakgaleri.domain.repository.EventRepository
import com.example.ortakgaleri.domain.repository.GalleryRepository
import com.example.ortakgaleri.domain.repository.InviteCodeRepository
import com.example.ortakgaleri.domain.repository.MediaRepository
import com.example.ortakgaleri.domain.repository.MemberRepository
import com.example.ortakgaleri.domain.strategy.AccessControlPolicy
import com.example.ortakgaleri.domain.strategy.DefaultStoragePolicyProvider
import com.example.ortakgaleri.domain.strategy.StoragePolicy
import com.example.ortakgaleri.domain.strategy.StoragePolicyProvider
import com.example.ortakgaleri.domain.usecase.CreateInviteCodeUseCase
import com.example.ortakgaleri.domain.usecase.CreateSpaceUseCase
import com.example.ortakgaleri.domain.usecase.EventLifecycleService
import com.example.ortakgaleri.domain.usecase.ExpireSweeper
import com.example.ortakgaleri.domain.usecase.ReconcileEventsUseCase
import com.example.ortakgaleri.domain.usecase.UploadMediaUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/**
 * Hilt bindings owned by the repository/presentation phase.
 *
 * All repositories adapt backend services (`BackendFactory` family) or the
 * app's private file directory to the domain repository ports. Keeping the
 * module in `data/repository` avoids touching the `di` package.
 */
@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {

    internal const val REPO_DIR = "repository"

    @Provides
    @Singleton
    fun provideFolderChannel(): FolderChannel = FolderChannel()

    @Provides
    @Singleton
    fun provideGalleryRepository(@ApplicationContext context: Context): GalleryRepository =
        LocalGalleryRepository(File(context.filesDir, REPO_DIR))

    @Provides
    @Singleton
    fun provideFolderCodeStore(): FolderCodeStore = FolderCodeStore()

    @Provides
    @Singleton
    fun provideMemberRepository(@ApplicationContext context: Context): MemberRepository =
        LocalMemberRepository(File(context.filesDir, REPO_DIR))

    @Provides
    @Singleton
    fun provideEventRepository(@ApplicationContext context: Context): EventRepository =
        LocalEventRepository(File(context.filesDir, REPO_DIR))

    @Provides
    @Singleton
    fun provideInviteCodeRepository(@ApplicationContext context: Context): InviteCodeRepository =
        LocalInviteCodeRepository(File(context.filesDir, REPO_DIR))

    @Provides
    @Singleton
    fun provideMediaRepository(
        remote: RemoteDataSource,
        storage: BackendMediaStorage,
        @ApplicationContext context: Context,
    ): MediaRepository = BackendMediaRepository(
        remote = remote,
        storage = storage,
        rootDir = File(context.filesDir, REPO_DIR),
    )

    @Provides
    @Singleton
    fun provideRealtimePublisher(realtime: RealtimeChannel): RealtimePublisher =
        BackendRealtimePublisher(realtime)

    @Provides
    @Singleton
    fun provideFolderEventStream(
        channel: FolderChannel,
        realtime: RealtimeChannel,
    ): FolderEventStream = FolderEventStream(channel, realtime)

    @Provides
    @Singleton
    fun provideStoragePolicyProvider(): StoragePolicyProvider = DefaultStoragePolicyProvider()

    @Provides
    @Singleton
    fun provideStoragePolicy(provider: StoragePolicyProvider): StoragePolicy =
        ModeAwareStoragePolicy(provider)

    @Provides
    @Singleton
    fun provideInviteCodeGenerator(): InviteCodeGenerator = SecureInviteCodeGenerator()

    @Provides
    @Singleton
    fun provideMediaUploader(
        storage: DomainMediaStorage,
        exifReader: ExifReader,
        thumbnailEncoder: ThumbnailEncoder,
    ): MediaUploader = UploadPipeline.build(storage, exifReader, thumbnailEncoder)

    @Provides
    @Singleton
    fun provideUploadMediaUseCase(
        idGenerator: IdGenerator,
        clock: Clock,
        uploader: MediaUploader,
        storagePolicy: StoragePolicy,
        mediaRepository: MediaRepository,
        folderChannel: FolderChannel,
        eventRepository: EventRepository,
        realtimePublisher: RealtimePublisher,
    ): UploadMediaUseCase = UploadMediaUseCase(
        idGenerator = idGenerator,
        clock = clock,
        uploader = uploader,
        storagePolicy = storagePolicy,
        mediaRepository = mediaRepository,
        channel = folderChannel,
        eventRepository = eventRepository,
        realtimePublisher = realtimePublisher,
    )

    @Provides
    @Singleton
    fun provideCreateSpaceUseCase(
        idGenerator: IdGenerator,
        galleryRepository: GalleryRepository,
        eventRepository: EventRepository,
        storagePolicyProvider: StoragePolicyProvider,
    ): CreateSpaceUseCase = CreateSpaceUseCase(
        idGenerator = idGenerator,
        galleryRepository = galleryRepository,
        eventRepository = eventRepository,
        storagePolicyProvider = storagePolicyProvider,
    )

    @Provides
    @Singleton
    fun provideEventLifecycleService(
        clock: Clock,
        eventRepository: EventRepository,
        mediaRepository: MediaRepository,
        storage: DomainMediaStorage,
        storagePolicy: StoragePolicy,
    ): EventLifecycleService = EventLifecycleService(
        clock = clock,
        eventRepository = eventRepository,
        notifier = EventNotifier { _, _, _ -> },
        sweeper = ExpireSweeper(
            clock = clock,
            mediaRepository = mediaRepository,
            storage = storage,
            policy = storagePolicy,
        ),
    )

    @Provides
    @Singleton
    fun provideReconcileEventsUseCase(
        eventRepository: EventRepository,
        lifecycleService: EventLifecycleService,
    ): ReconcileEventsUseCase = ReconcileEventsUseCase(eventRepository, lifecycleService)

    @Provides
    @Singleton
    fun provideCreateInviteCodeUseCase(
        clock: Clock,
        eventRepository: EventRepository,
        memberRepository: MemberRepository,
        inviteCodeRepository: InviteCodeRepository,
        inviteCodeGenerator: InviteCodeGenerator,
    ): CreateInviteCodeUseCase = CreateInviteCodeUseCase(
        clock = clock,
        eventRepository = eventRepository,
        memberRepository = memberRepository,
        inviteCodeRepository = inviteCodeRepository,
        generator = inviteCodeGenerator,
        accessControl = AccessControlPolicy(),
    )

    @Provides
    @Singleton
    fun provideOriginalMediaProxy(
        storage: DomainMediaStorage,
        mediaCacheDao: com.example.ortakgaleri.data.local.MediaCacheDao,
        clock: Clock,
        @ApplicationContext context: Context,
    ): OriginalMediaProxy = OriginalMediaProxy(
        storage = storage,
        mediaCacheDao = mediaCacheDao,
        clock = clock,
        cacheRoot = File(context.cacheDir, "media"),
    )

    @Provides
    @Singleton
    fun provideGalleryWriter(
        clock: Clock,
        @ApplicationContext context: Context,
    ): GalleryWriter = MediaStoreGalleryWriterAdapter(context.contentResolver, clock)

    @Provides
    @Singleton
    fun provideOriginalMediaDownloader(
        proxy: OriginalMediaProxy,
        galleryWriter: GalleryWriter,
        @ApplicationContext context: Context,
    ): OriginalMediaDownloader = OriginalMediaDownloader(
        proxy = proxy,
        galleryWriter = galleryWriter,
        fallbackDir = File(context.filesDir, "downloads"),
    )
}
