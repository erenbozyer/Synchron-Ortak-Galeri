package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Album
import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.EventSpace
import com.example.ortakgaleri.domain.model.FolderSpace
import com.example.ortakgaleri.domain.model.StorageMode
import com.example.ortakgaleri.domain.port.IdGenerator
import com.example.ortakgaleri.domain.repository.EventRepository
import com.example.ortakgaleri.domain.repository.GalleryRepository
import com.example.ortakgaleri.domain.state.Scheduled
import com.example.ortakgaleri.domain.strategy.StoragePolicyProvider
import com.example.ortakgaleri.domain.strategy.newEventSchedule
import java.time.Instant

/** Input for creating a persistent folder space. */
sealed interface CreateSpaceRequest {
    data class Folder(
        val name: String,
        val parentId: String? = null,
        val storageMode: StorageMode = StorageMode.TEMPORARY,
    ) : CreateSpaceRequest

    data class EventRoom(
        val name: String,
        val start: Instant,
        val end: Instant,
        val ownerId: String? = null,
        val storageMode: StorageMode = StorageMode.TEMPORARY,
    ) : CreateSpaceRequest
}

/** Result of creating a space; both the domain space and persisted entity are returned. */
sealed interface CreatedSpace {
    data class Folder(val space: FolderSpace, val album: Album) : CreatedSpace

    data class EventRoom(val space: EventSpace, val event: Event) : CreatedSpace
}

/**
 * Creates folders and event rooms with an explicit storage mode (UC1/UC8/UC12).
 *
 * Storage mode selection goes exclusively through [StoragePolicyProvider]; the
 * chosen policy derives the event schedule's `expiresAt` via
 * [newEventSchedule], so `TemporaryPolicy` gives `end + 24h` and
 * `PermanentArchive` gives `null`. `EventSchedule` enforces `end > start` and
 * `expiresAt == null || expiresAt >= end`; invalid windows raise
 * [IllegalArgumentException] before anything is persisted.
 */
class CreateSpaceUseCase(
    private val idGenerator: IdGenerator,
    private val galleryRepository: GalleryRepository,
    private val eventRepository: EventRepository,
    private val storagePolicyProvider: StoragePolicyProvider,
) {

    fun execute(request: CreateSpaceRequest): CreatedSpace = when (request) {
        is CreateSpaceRequest.Folder -> createFolder(
            name = request.name,
            parentId = request.parentId,
            storageMode = request.storageMode,
        )
        is CreateSpaceRequest.EventRoom -> createEventRoom(
            name = request.name,
            start = request.start,
            end = request.end,
            ownerId = request.ownerId,
            storageMode = request.storageMode,
        )
    }

    fun createFolder(
        name: String,
        parentId: String? = null,
        storageMode: StorageMode = StorageMode.TEMPORARY,
    ): CreatedSpace.Folder {
        val id = idGenerator.newId()
        val album = Album(id = id, name = name)
        val parent = parentId?.let { galleryRepository.findAlbum(it) }
        if (parentId != null && parent == null) {
            throw IllegalArgumentException("Unknown parent album: $parentId")
        }
        if (parent != null) {
            galleryRepository.saveAlbum(parent.withChild(album))
        }
        galleryRepository.saveAlbum(album)
        return CreatedSpace.Folder(
            space = FolderSpace(id = id, name = name, parentId = parentId, storageMode = storageMode),
            album = album,
        )
    }

    fun createEventRoom(
        name: String,
        start: Instant,
        end: Instant,
        ownerId: String? = null,
        storageMode: StorageMode = StorageMode.TEMPORARY,
    ): CreatedSpace.EventRoom {
        val policy = storagePolicyProvider.policyFor(storageMode)
        val schedule = policy.newEventSchedule(start = start, end = end)
        val id = idGenerator.newId()
        val event = Event(
            id = id,
            name = name,
            schedule = schedule,
            state = Scheduled,
            ownerId = ownerId,
            storageMode = storageMode,
        )
        eventRepository.save(event)
        return CreatedSpace.EventRoom(space = event.toSpace(), event = event)
    }
}
