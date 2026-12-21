package com.example.ortakgaleri.presentation.gallery

import com.example.ortakgaleri.data.backend.localdisk.LocalDiskBackendFactory
import com.example.ortakgaleri.data.proxy.OriginalMediaProxy
import com.example.ortakgaleri.data.repository.BackendMediaRepository
import com.example.ortakgaleri.data.repository.BackendRealtimePublisher
import com.example.ortakgaleri.data.repository.FolderCodeStore
import com.example.ortakgaleri.data.repository.FolderEventStream
import com.example.ortakgaleri.data.repository.LocalEventRepository
import com.example.ortakgaleri.data.repository.LocalGalleryRepository
import com.example.ortakgaleri.data.repository.ModeAwareStoragePolicy
import com.example.ortakgaleri.data.repository.OriginalMediaDownloader
import com.example.ortakgaleri.data.repository.TestClock
import com.example.ortakgaleri.data.repository.TestMediaCacheDao
import com.example.ortakgaleri.data.upload.BackendMediaStorageAdapter
import com.example.ortakgaleri.data.upload.ThumbnailEncoder
import com.example.ortakgaleri.data.upload.UploadPipeline
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.observer.FolderChannel
import com.example.ortakgaleri.domain.port.ExifReader
import com.example.ortakgaleri.domain.port.GalleryWriteResult
import com.example.ortakgaleri.domain.port.GalleryWriter
import com.example.ortakgaleri.domain.port.IdGenerator
import com.example.ortakgaleri.domain.strategy.DefaultStoragePolicyProvider
import com.example.ortakgaleri.domain.usecase.CreateSpaceUseCase
import com.example.ortakgaleri.domain.usecase.UploadMediaUseCase
import com.example.ortakgaleri.presentation.MainDispatcherRule
import com.example.ortakgaleri.presentation.entry.Session
import com.example.ortakgaleri.presentation.entry.SessionStore
import java.io.File
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class GalleryViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val now = Instant.parse("2026-12-20T10:00:00Z")

    private fun fixture(root: File = tempFolder.newFolder("gallery-fixture")): GalleryFixture =
        GalleryFixture(root, TestClock(now))

    @Test
    fun `folder list detail and sub-album navigation`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = fixture().viewModel()
        assertTrue(vm.uiState.value.rootAlbums.isEmpty())

        vm.createFolder("Trip")
        advanceUntilIdle()
        val root = vm.uiState.value.rootAlbums.single()
        assertEquals("Trip", root.name)

        vm.openAlbum(root.id)
        assertEquals("Trip", vm.uiState.value.selectedAlbumName)
        assertTrue(vm.uiState.value.inAlbumDetail)

        vm.createSubAlbum("Day 1")
        advanceUntilIdle()
        val child = vm.uiState.value.subAlbums.single()
        assertEquals("Day 1", child.name)

        vm.openAlbum(child.id)
        assertEquals("Day 1", vm.uiState.value.selectedAlbumName)

        vm.goBack()
        assertEquals("Trip", vm.uiState.value.selectedAlbumName)
        vm.goBack()
        assertNull(vm.uiState.value.selectedAlbumId)
        assertEquals(1, vm.uiState.value.rootAlbums.size)
    }

    @Test
    fun `upload is visible to a second session through the realtime folder stream`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val fx = fixture()
            val firstSession = fx.viewModel()
            firstSession.createFolder("Trip")
            advanceUntilIdle()
            val albumId = firstSession.uiState.value.rootAlbums.single().id
            firstSession.openAlbum(albumId)

            val secondSession = fx.viewModel()
            secondSession.openAlbum(albumId)
            assertTrue(secondSession.uiState.value.media.isEmpty())

            val bytes = "photo-bytes".toByteArray()
            firstSession.uploadMedia(
                name = "photo.jpg",
                mimeType = "image/jpeg",
                bytes = bytes,
            )
            advanceUntilIdle()

            assertEquals(1, firstSession.uiState.value.media.size)
            assertEquals(1, secondSession.uiState.value.media.size)
            assertEquals("photo.jpg", secondSession.uiState.value.media.single().name)

            val stored = fx.mediaRepository.findBySpace(albumId).single()
            assertArrayEquals(bytes, fx.storage.download(stored.storageKey))
            assertEquals(bytes.size.toLong(), stored.sizeBytes)
        }

    @Test
    fun `a restarted session reloads the uploaded media from disk`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val root = tempFolder.newFolder("restart-fixture")
            val fx = fixture(root)
            val vm = fx.viewModel()
            vm.createFolder("Trip")
            advanceUntilIdle()
            val albumId = vm.uiState.value.rootAlbums.single().id
            vm.openAlbum(albumId)
            vm.uploadMedia("photo.jpg", "image/jpeg", "bytes".toByteArray())
            advanceUntilIdle()

            // New adapter instances over the same directories simulate a process restart.
            val restarted = fixture(root).viewModel()
            restarted.openAlbum(albumId)
            assertEquals(1, restarted.uiState.value.media.size)
            assertEquals("photo.jpg", restarted.uiState.value.media.single().name)
        }

    @Test
    fun `download original writes through the gallery writer`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val fx = fixture()
            val vm = fx.viewModel()
            vm.createFolder("Trip")
            advanceUntilIdle()
            val albumId = vm.uiState.value.rootAlbums.single().id
            vm.openAlbum(albumId)
            val bytes = "download-me".toByteArray()
            vm.uploadMedia("photo.jpg", "image/jpeg", bytes)
            advanceUntilIdle()
            val mediaId = vm.uiState.value.media.single().id

            vm.downloadOriginal(mediaId)
            advanceUntilIdle()

            val downloaded = vm.uiState.value.downloaded
            assertTrue(downloaded != null && downloaded.viaGallery)
            assertArrayEquals(bytes, fx.galleryWriter.writes.single())
            assertEquals("content://test/$mediaId", downloaded!!.location)
        }

    @Test
    fun `empty folder name reports a message instead of creating an album`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val vm = fixture().viewModel()
            vm.createFolder("   ")
            advanceUntilIdle()
            assertTrue(vm.uiState.value.rootAlbums.isEmpty())
            assertTrue(vm.uiState.value.message!!.contains("boş"))
        }

    @Test
    fun `uploads are attributed to the signed in guest name`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val fx = fixture()
            val admin = fx.viewModel(Session("Yönetici", Role.ADMIN))
            admin.createFolder("Trip")
            advanceUntilIdle()
            val albumId = admin.uiState.value.rootAlbums.single().id

            val guest = fx.viewModel(
                Session("Ayşe", Role.VIEWER, folderCode = "123456", folderId = albumId),
            )
            assertEquals("Ayşe", guest.uiState.value.currentUserName)
            assertEquals(Role.VIEWER, guest.uiState.value.role)
            assertTrue(guest.uiState.value.inAlbumDetail)

            guest.uploadMedia("foto.jpg", "image/jpeg", "misafir-fotografi".toByteArray())
            advanceUntilIdle()

            val uploaded = guest.uiState.value.media.single()
            assertEquals("foto.jpg", uploaded.name)
            assertEquals("Ayşe", uploaded.uploadedBy)
        }

    @Test
    fun `deleting and creating folders is admin only`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val fx = fixture()
            val admin = fx.viewModel(Session("Yönetici", Role.ADMIN))
            admin.createFolder("Trip")
            advanceUntilIdle()
            val albumId = admin.uiState.value.rootAlbums.single().id

            val guest = fx.viewModel(Session("Ayşe", Role.VIEWER))
            guest.refreshRoots()
            assertEquals(1, guest.uiState.value.rootAlbums.size)

            guest.deleteFolder(albumId)
            advanceUntilIdle()
            assertEquals(albumId, fx.galleryRepository.findAlbum(albumId)?.id)
            assertTrue(guest.uiState.value.messageIsError)

            guest.createFolder("Yetkisiz")
            advanceUntilIdle()
            assertEquals(1, fx.galleryRepository.rootAlbums().size)
            assertTrue(guest.uiState.value.message!!.contains("yönetici"))

            admin.openAlbum(albumId)
            admin.deleteFolder(albumId)
            advanceUntilIdle()
            assertNull(fx.galleryRepository.findAlbum(albumId))
            assertTrue(admin.uiState.value.rootAlbums.isEmpty())
            assertTrue(!admin.uiState.value.inAlbumDetail)
            assertTrue(admin.uiState.value.message!!.contains("silindi"))
        }

    @Test
    fun `selecting a media item keeps it in state until cleared`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val fx = fixture()
            val admin = fx.viewModel()
            admin.createFolder("Trip")
            advanceUntilIdle()
            admin.openAlbum(admin.uiState.value.rootAlbums.single().id)
            admin.uploadMedia("foto.jpg", "image/jpeg", "veri".toByteArray())
            advanceUntilIdle()
            val media = admin.uiState.value.media.single()
            assertNull(admin.uiState.value.selectedMedia)

            admin.selectMedia(media)
            assertEquals(media, admin.uiState.value.selectedMedia)

            admin.clearSelectedMedia()
            assertNull(admin.uiState.value.selectedMedia)
        }
}

private class GalleryFixture(
    private val rootDir: File,
    private val clock: TestClock,
) {
    private val repoDir = File(rootDir, "repository")
    private val backend = LocalDiskBackendFactory(File(rootDir, "backend"))

    val galleryRepository = LocalGalleryRepository(repoDir)
    val mediaRepository = BackendMediaRepository(backend.remote(), backend.storage(), repoDir)
    val eventRepository = LocalEventRepository(repoDir)
    val storage = BackendMediaStorageAdapter(backend.storage())

    private val folderChannel = FolderChannel()
    private val folderEventStream = FolderEventStream(folderChannel, backend.realtime())
    private val realtimePublisher = BackendRealtimePublisher(backend.realtime())
    private val uploader = UploadPipeline.build(
        storage = storage,
        exifReader = ExifReader { emptyMap() },
        thumbnailEncoder = ThumbnailEncoder { _, _ -> null },
    )
    private val policy = ModeAwareStoragePolicy(DefaultStoragePolicyProvider())

    private var ids = 0
    private val uploadMediaUseCase = UploadMediaUseCase(
        idGenerator = IdGenerator { "media-${++ids}" },
        clock = clock,
        uploader = uploader,
        storagePolicy = policy,
        mediaRepository = mediaRepository,
        channel = folderChannel,
        eventRepository = eventRepository,
        realtimePublisher = realtimePublisher,
    )
    private val createSpaceUseCase = CreateSpaceUseCase(
        idGenerator = IdGenerator { "album-${++ids}" },
        galleryRepository = galleryRepository,
        eventRepository = eventRepository,
        storagePolicyProvider = DefaultStoragePolicyProvider(),
    )
    private val proxy = OriginalMediaProxy(
        storage = storage,
        mediaCacheDao = TestMediaCacheDao(),
        clock = clock,
        cacheRoot = File(rootDir, "cache"),
    )
    val galleryWriter = RecordingGalleryWriter()
    val sessionStore = SessionStore()
    private val folderCodeStore = FolderCodeStore()
    private val downloader = OriginalMediaDownloader(
        proxy = proxy,
        galleryWriter = galleryWriter,
        fallbackDir = File(rootDir, "downloads"),
    )

    fun viewModel(session: Session = Session("Test Yönetici", Role.ADMIN)): GalleryViewModel {
        sessionStore.signIn(session)
        return GalleryViewModel(
            galleryRepository = galleryRepository,
            mediaRepository = mediaRepository,
            createSpaceUseCase = createSpaceUseCase,
            uploadMediaUseCase = uploadMediaUseCase,
            folderEventStream = folderEventStream,
            downloader = downloader,
            sessionStore = sessionStore,
            folderCodeStore = folderCodeStore,
        )
    }
}

private class RecordingGalleryWriter : GalleryWriter {
    val writes = mutableListOf<ByteArray>()

    override fun write(
        media: com.example.ortakgaleri.domain.model.MediaItem,
        bytes: ByteArray,
        exif: Map<String, String>,
    ): GalleryWriteResult {
        writes.add(bytes.copyOf())
        return GalleryWriteResult(
            uri = "content://test/${media.id}",
            sizeBytes = bytes.size.toLong(),
            sha256 = media.sha256,
        )
    }
}
