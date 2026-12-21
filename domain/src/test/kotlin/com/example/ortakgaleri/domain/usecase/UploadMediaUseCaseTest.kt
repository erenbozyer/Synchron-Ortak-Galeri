package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.model.EventSpace
import com.example.ortakgaleri.domain.model.FolderSpace
import com.example.ortakgaleri.domain.observer.FolderChannel
import com.example.ortakgaleri.domain.observer.FolderEvent
import com.example.ortakgaleri.domain.port.IdGenerator
import com.example.ortakgaleri.domain.port.MediaUploader
import com.example.ortakgaleri.domain.port.MediaUploadResult
import com.example.ortakgaleri.domain.port.UploadRequest
import com.example.ortakgaleri.domain.strategy.PermanentArchive
import com.example.ortakgaleri.domain.strategy.TemporaryPolicy
import com.example.ortakgaleri.domain.testing.ConstantIdGenerator
import com.example.ortakgaleri.domain.testing.FakeMediaRepository
import com.example.ortakgaleri.domain.testing.FixedClock
import com.example.ortakgaleri.domain.testing.SequenceIdGenerator
import com.example.ortakgaleri.domain.testing.expectThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class UploadMediaUseCaseTest {

    private val now: Instant = Instant.parse("2026-10-05T14:30:00Z")
    private val folder = FolderSpace("f1", "Holiday")

    private class RecordingUploader(
        private val onUpload: (UploadRequest) -> Unit = {},
        private val produce: (UploadRequest) -> MediaUploadResult = { request ->
            MediaUploadResult(
                mediaId = request.mediaId,
                storageKey = "objects/${request.mediaId}",
                sizeBytes = request.bytes.size.toLong(),
            )
        },
    ) : MediaUploader {
        val requests = mutableListOf<UploadRequest>()

        override fun upload(request: UploadRequest): MediaUploadResult {
            onUpload(request)
            requests.add(request)
            return produce(request)
        }
    }

    @Test
    fun uploadReservesPendingRecordRunsPipelinePersistsAndNotifies() {
        val clock = FixedClock(now)
        val repository = FakeMediaRepository()
        var pendingDuringUpload: com.example.ortakgaleri.domain.model.MediaItem? = null
        val uploader = RecordingUploader(
            onUpload = { pendingDuringUpload = repository.findById("media-123") },
            produce = { request ->
                MediaUploadResult(
                    mediaId = request.mediaId,
                    storageKey = "objects/${request.mediaId}",
                    sizeBytes = request.bytes.size.toLong(),
                    sha256 = "abc123",
                    exif = mapOf("DateTimeOriginal" to "2026:10:05 10:00:00"),
                    thumbnailBytes = byteArrayOf(7, 8),
                    thumbnailKey = "thumbs/${request.mediaId}",
                )
            },
        )
        val channel = FolderChannel()
        val events = mutableListOf<FolderEvent>()
        val subscription = channel.subscribe { events.add(it) }
        val bytes = byteArrayOf(1, 2, 3, 4)
        val useCase = UploadMediaUseCase(
            idGenerator = SequenceIdGenerator(listOf("media-123")),
            clock = clock,
            uploader = uploader,
            storagePolicy = TemporaryPolicy(),
            mediaRepository = repository,
            channel = channel,
        )

        val uploaded = useCase.execute(
            space = folder,
            name = "beach.jpg",
            bytes = bytes,
            mimeType = "image/jpeg",
            uploadedBy = "member-1",
        )

        // Pending record existed in the repository before the uploader ran.
        assertNotNull(pendingDuringUpload)
        assertEquals("media-123", pendingDuringUpload!!.id)
        assertEquals(4L, pendingDuringUpload!!.sizeBytes)
        assertEquals("", pendingDuringUpload!!.storageKey)
        assertEquals("f1", repository.spaceOf("media-123"))
        assertEquals(2, repository.saveCalls)

        val request = uploader.requests.single()
        assertEquals("media-123", request.mediaId)
        assertEquals("f1", request.spaceId)
        assertEquals("beach.jpg", request.name)
        assertEquals("image/jpeg", request.mimeType)
        assertEquals("member-1", request.uploadedBy)
        assertEquals(now, request.uploadedAt)
        assertTrue(bytes.contentEquals(request.bytes))

        val media = uploaded.media
        assertEquals("media-123", media.id)
        assertEquals("beach.jpg", media.name)
        assertEquals(4L, media.sizeBytes)
        assertEquals("image/jpeg", media.mimeType)
        assertEquals("objects/media-123", media.storageKey)
        assertEquals("thumbs/media-123", media.thumbnailKey)
        assertEquals("abc123", media.sha256)
        assertEquals("2026:10:05 10:00:00", media.exif["DateTimeOriginal"])
        assertEquals(now, media.uploadedAt)
        assertEquals("member-1", media.uploadedBy)
        assertEquals("f1", media.spaceId)
        assertEquals(now.plus(Duration.ofHours(72)), uploaded.expiresAt)
        assertEquals(media, repository.findById("media-123"))

        val event = events.single() as FolderEvent.MediaAdded
        assertEquals("f1", event.folderId)
        assertEquals(media, event.media)

        subscription.unsubscribe()
    }

    @Test
    fun uploadIntoEventSpaceUsesEventEndPlus24HoursFromPolicy() {
        val eventStart = now
        val eventEnd = now.plus(Duration.ofHours(2))
        val schedule = EventSchedule(eventStart, eventEnd, eventEnd.plus(Duration.ofHours(24)))
        val eventSpace = EventSpace("e1", "Trip", schedule)
        val repository = FakeMediaRepository()
        val useCase = UploadMediaUseCase(
            idGenerator = SequenceIdGenerator(listOf("media-1")),
            clock = FixedClock(now),
            uploader = RecordingUploader(),
            storagePolicy = TemporaryPolicy(),
            mediaRepository = repository,
        )

        val uploaded = useCase.execute(eventSpace, "mountain.jpg", byteArrayOf(9, 9))

        assertEquals(eventEnd.plus(Duration.ofHours(24)), uploaded.expiresAt)
        assertEquals("e1", uploaded.media.spaceId)
        assertEquals("mime default is jpeg", "image/jpeg", uploaded.media.mimeType)
        assertEquals(uploaded.media, repository.findById("media-1"))
    }

    @Test
    fun permanentArchiveUploadHasNoExpiry() {
        val repository = FakeMediaRepository()
        val useCase = UploadMediaUseCase(
            idGenerator = SequenceIdGenerator(listOf("archive-1")),
            clock = FixedClock(now),
            uploader = RecordingUploader(),
            storagePolicy = PermanentArchive(),
            mediaRepository = repository,
        )

        val uploaded = useCase.execute(folder, "old.jpg", byteArrayOf(1))

        assertNull(uploaded.expiresAt)
        assertNotNull(repository.findById("archive-1"))
    }

    @Test
    fun identicalClientGeneratedIdUpsertsSingleRecord() {
        val repository = FakeMediaRepository()
        val channel = FolderChannel()
        val events = mutableListOf<FolderEvent>()
        val subscription = channel.subscribe { events.add(it) }
        val idGenerator: IdGenerator = ConstantIdGenerator("dup")
        val useCase = UploadMediaUseCase(
            idGenerator = idGenerator,
            clock = FixedClock(now),
            uploader = RecordingUploader(),
            storagePolicy = TemporaryPolicy(),
            mediaRepository = repository,
            channel = channel,
        )

        useCase.execute(folder, "first.jpg", byteArrayOf(1, 2))
        useCase.execute(folder, "second.jpg", byteArrayOf(3, 4, 5))

        assertEquals(1, repository.size())
        assertEquals("second.jpg", repository.findById("dup")!!.name)
        assertEquals(3L, repository.findById("dup")!!.sizeBytes)
        assertEquals(4, repository.saveCalls) // two upsert steps per execute
        assertEquals(2, events.size)
        subscription.unsubscribe()
    }

    @Test
    fun uploadIntoEventBeforeStartIsRejectedBeforeAnyWrite() {
        val schedule = EventSchedule(
            start = now.plus(Duration.ofHours(1)),
            end = now.plus(Duration.ofHours(3)),
            expiresAt = now.plus(Duration.ofHours(27)),
        )
        val eventSpace = EventSpace("e1", "Trip", schedule)
        val repository = FakeMediaRepository()
        val uploader = RecordingUploader()
        val useCase = UploadMediaUseCase(
            idGenerator = SequenceIdGenerator(listOf("media-1")),
            clock = FixedClock(now),
            uploader = uploader,
            storagePolicy = TemporaryPolicy(),
            mediaRepository = repository,
        )

        val failure = expectThrows<UploadNotAllowedException> {
            useCase.execute(eventSpace, "early.jpg", byteArrayOf(1))
        }

        assertEquals("e1", failure.spaceId)
        assertEquals(com.example.ortakgaleri.domain.state.Scheduled, failure.state)
        assertTrue(uploader.requests.isEmpty())
        assertEquals(0, repository.saveCalls)
        assertEquals(0, repository.size())
    }

    @Test
    fun uploadIntoEventAtEndBoundaryIsRejected() {
        val schedule = EventSchedule(
            start = now.minus(Duration.ofHours(2)),
            end = now,
            expiresAt = now.plus(Duration.ofHours(24)),
        )
        val eventSpace = EventSpace("e1", "Trip", schedule)
        val repository = FakeMediaRepository()
        val uploader = RecordingUploader()
        val useCase = UploadMediaUseCase(
            idGenerator = SequenceIdGenerator(listOf("media-1")),
            clock = FixedClock(now),
            uploader = uploader,
            storagePolicy = TemporaryPolicy(),
            mediaRepository = repository,
        )

        val failure = expectThrows<UploadNotAllowedException> {
            useCase.execute(eventSpace, "late.jpg", byteArrayOf(1))
        }

        assertEquals(com.example.ortakgaleri.domain.state.Ended, failure.state)
        assertTrue(uploader.requests.isEmpty())
        assertEquals(0, repository.saveCalls)
    }

    @Test
    fun uploadIntoExpiredEventIsRejected() {
        val schedule = EventSchedule(
            start = now.minus(Duration.ofHours(30)),
            end = now.minus(Duration.ofHours(25)),
            expiresAt = now,
        )
        val eventSpace = EventSpace("e1", "Trip", schedule, com.example.ortakgaleri.domain.model.StorageMode.TEMPORARY)
        val repository = FakeMediaRepository()
        val uploader = RecordingUploader()
        val useCase = UploadMediaUseCase(
            idGenerator = SequenceIdGenerator(listOf("media-1")),
            clock = FixedClock(now),
            uploader = uploader,
            storagePolicy = TemporaryPolicy(),
            mediaRepository = repository,
        )

        val failure = expectThrows<UploadNotAllowedException> {
            useCase.execute(eventSpace, "gone.jpg", byteArrayOf(1))
        }

        assertEquals(com.example.ortakgaleri.domain.state.Expired, failure.state)
        assertTrue(uploader.requests.isEmpty())
        assertEquals(0, repository.saveCalls)
    }

    @Test
    fun persistedExpiredEventStateWinsOverActiveSchedule() {
        val activeSchedule = EventSchedule(
            start = now.minus(Duration.ofHours(1)),
            end = now.plus(Duration.ofHours(1)),
            expiresAt = now.plus(Duration.ofHours(25)),
        )
        val event = com.example.ortakgaleri.domain.model.Event(
            id = "e1",
            name = "Trip",
            schedule = activeSchedule,
            state = com.example.ortakgaleri.domain.state.Expired,
        )
        val eventRepository = com.example.ortakgaleri.domain.testing.FakeEventRepository(listOf(event))
        val repository = FakeMediaRepository()
        val uploader = RecordingUploader()
        val useCase = UploadMediaUseCase(
            idGenerator = SequenceIdGenerator(listOf("media-1")),
            clock = FixedClock(now),
            uploader = uploader,
            storagePolicy = TemporaryPolicy(),
            mediaRepository = repository,
            eventRepository = eventRepository,
        )

        val failure = expectThrows<UploadNotAllowedException> {
            useCase.execute(event.toSpace(), "gone.jpg", byteArrayOf(1))
        }

        assertEquals(com.example.ortakgaleri.domain.state.Expired, failure.state)
        assertTrue(uploader.requests.isEmpty())
        assertEquals(0, repository.saveCalls)
    }

    @Test
    fun successfulUploadPublishesRealtimeFolderEventAfterPersistence() {
        val repository = FakeMediaRepository()
        val publisher = com.example.ortakgaleri.domain.testing.RecordingRealtimePublisher()
        val useCase = UploadMediaUseCase(
            idGenerator = SequenceIdGenerator(listOf("media-rt")),
            clock = FixedClock(now),
            uploader = RecordingUploader(),
            storagePolicy = TemporaryPolicy(),
            mediaRepository = repository,
            realtimePublisher = publisher,
        )

        useCase.execute(folder, "rt.jpg", byteArrayOf(5, 6))

        val (spaceId, event) = publisher.published.single()
        assertEquals("f1", spaceId)
        val added = event as FolderEvent.MediaAdded
        assertEquals("f1", added.folderId)
        assertEquals("media-rt", added.media.id)
        assertEquals(added.media, repository.findById("media-rt"))
    }
}
