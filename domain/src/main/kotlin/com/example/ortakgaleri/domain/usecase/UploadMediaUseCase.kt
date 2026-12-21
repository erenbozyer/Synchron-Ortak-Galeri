package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.EventSpace
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.model.Space
import com.example.ortakgaleri.domain.observer.FolderEvent
import com.example.ortakgaleri.domain.observer.Subject
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.port.IdGenerator
import com.example.ortakgaleri.domain.port.MediaUploader
import com.example.ortakgaleri.domain.port.RealtimePublisher
import com.example.ortakgaleri.domain.port.UploadRequest
import com.example.ortakgaleri.domain.repository.EventRepository
import com.example.ortakgaleri.domain.repository.MediaRepository
import com.example.ortakgaleri.domain.state.EventState
import com.example.ortakgaleri.domain.strategy.StoragePolicy
import java.time.Instant

/** Result of uploading one photo into a space. */
data class UploadedMedia(
    val media: MediaItem,
    val expiresAt: Instant?,
)

/** Thrown before any storage write when the event room does not allow uploads. */
class UploadNotAllowedException(
    val spaceId: String,
    val state: EventState,
) : IllegalStateException("Upload is not allowed in event room $spaceId while it is $state")

/**
 * Entry point for uploading a photo (acts as a facade over the upload pipeline).
 *
 * Order of operations:
 * 0. For an event room, resolve the current [EventState] from the clock and the
 *    persisted event (falling back to the space's schedule) and reject the
 *    upload unless the state allows it. This runs before any write.
 * 1. Generate the client-side `mediaId` and reserve/persist the pending record
 *    before touching storage (idempotent upload: same id upserts).
 * 2. Run the decorator chain via [MediaUploader].
 * 3. Persist the completed record, notify local observers and publish the
 *    realtime event.
 * 4. Compute `expiresAt` only through [StoragePolicy].
 */
class UploadMediaUseCase(
    private val idGenerator: IdGenerator,
    private val clock: Clock,
    private val uploader: MediaUploader,
    private val storagePolicy: StoragePolicy,
    private val mediaRepository: MediaRepository,
    private val channel: Subject<FolderEvent>? = null,
    private val eventRepository: EventRepository? = null,
    private val realtimePublisher: RealtimePublisher? = null,
) {

    fun execute(
        space: Space,
        name: String,
        bytes: ByteArray,
        mimeType: String = "image/jpeg",
        uploadedBy: String? = null,
    ): UploadedMedia {
        val now = clock.now()
        requireUploadAllowed(space, now)
        val mediaId = idGenerator.newId()

        val pending = MediaItem(
            id = mediaId,
            name = name,
            sizeBytes = bytes.size.toLong(),
            mimeType = mimeType,
            uploadedAt = now,
            uploadedBy = uploadedBy,
            spaceId = space.id,
        )
        // Written to Room before upload so idempotency survives process death.
        mediaRepository.save(pending, space.id)

        val result = uploader.upload(
            UploadRequest(
                mediaId = mediaId,
                spaceId = space.id,
                name = name,
                mimeType = mimeType,
                uploadedBy = uploadedBy,
                uploadedAt = now,
                bytes = bytes,
            )
        )

        val media = pending.copy(
            storageKey = result.storageKey,
            sizeBytes = result.sizeBytes,
            sha256 = result.sha256,
            exif = result.exif,
            thumbnailKey = result.thumbnailKey,
        )
        mediaRepository.save(media, space.id)
        val event = FolderEvent.MediaAdded(space.id, media)
        channel?.notifyObservers(event)
        realtimePublisher?.publish(space.id, event)

        return UploadedMedia(
            media = media,
            expiresAt = storagePolicy.expiresAt(now, space),
        )
    }

    /**
     * Event rooms may only accept uploads while `canUpload()` is true. The
     * persisted event state wins over the space snapshot; when no repository or
     * record is available the schedule is resolved purely.
     */
    private fun requireUploadAllowed(space: Space, now: Instant) {
        if (space !is EventSpace) return
        val event = eventRepository?.findById(space.id)
        val schedule = event?.schedule ?: space.schedule
        val state = event?.state?.advance(now, schedule) ?: EventState.resolve(now, schedule)
        if (!state.canUpload()) throw UploadNotAllowedException(space.id, state)
    }
}
