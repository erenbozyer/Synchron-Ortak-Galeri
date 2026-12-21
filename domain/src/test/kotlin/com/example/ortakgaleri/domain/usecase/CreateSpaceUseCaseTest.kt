package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Album
import com.example.ortakgaleri.domain.model.EventSpace
import com.example.ortakgaleri.domain.model.FolderSpace
import com.example.ortakgaleri.domain.model.StorageMode
import com.example.ortakgaleri.domain.state.Scheduled
import com.example.ortakgaleri.domain.strategy.DefaultStoragePolicyProvider
import com.example.ortakgaleri.domain.strategy.PermanentArchive
import com.example.ortakgaleri.domain.strategy.TemporaryPolicy
import com.example.ortakgaleri.domain.testing.FakeEventRepository
import com.example.ortakgaleri.domain.testing.FakeGalleryRepository
import com.example.ortakgaleri.domain.testing.SequenceIdGenerator
import com.example.ortakgaleri.domain.testing.expectThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class CreateSpaceUseCaseTest {

    private val start: Instant = Instant.parse("2026-09-10T08:00:00Z")
    private val end: Instant = start.plus(Duration.ofHours(2))

    private class Fixture(ids: List<String> = listOf("id-1", "id-2")) {
        val gallery = FakeGalleryRepository()
        val events = FakeEventRepository()
        val provider = DefaultStoragePolicyProvider()
        val useCase = CreateSpaceUseCase(
            idGenerator = SequenceIdGenerator(ids),
            galleryRepository = gallery,
            eventRepository = events,
            storagePolicyProvider = provider,
        )
    }

    @Test
    fun createFolderPersistsAlbumAndChosenStorageMode() {
        val fx = Fixture()

        val created = fx.useCase.execute(
            CreateSpaceRequest.Folder(
                name = "Holiday",
                storageMode = StorageMode.PERMANENT,
            ),
        )

        assertTrue(created is CreatedSpace.Folder)
        val folder = created as CreatedSpace.Folder
        assertEquals("id-1", folder.space.id)
        assertEquals("Holiday", folder.space.name)
        assertNull(folder.space.parentId)
        assertEquals(StorageMode.PERMANENT, folder.space.storageMode)
        assertEquals(Album("id-1", "Holiday"), folder.album)
        assertEquals(folder.album, fx.gallery.findAlbum("id-1"))
        assertTrue(fx.provider.policyFor(folder.space) is PermanentArchive)
    }

    @Test
    fun nestedFolderIsAddedToParentWithoutMutatingPreviousSnapshot() {
        val fx = Fixture(ids = listOf("parent", "child"))
        val parent = fx.useCase.createFolder("Trip")

        val child = fx.useCase.createFolder("Day 1", parentId = "parent")

        assertTrue(parent.album.children.isEmpty())
        assertEquals("parent", child.space.parentId)
        val storedParent = fx.gallery.findAlbum("parent")!!
        assertEquals(1, storedParent.children.size)
        assertEquals("child", storedParent.childById("child")?.id)
        assertEquals(Album("child", "Day 1"), fx.gallery.findAlbum("child"))
    }

    @Test
    fun folderWithUnknownParentIsRejectedBeforePersisting() {
        val fx = Fixture()

        expectThrows<IllegalArgumentException> {
            fx.useCase.createFolder("Orphan", parentId = "missing")
        }

        assertTrue(fx.gallery.albums.isEmpty())
    }

    @Test
    fun temporaryEventDerivesScheduleExpiryFromSelectedPolicy() {
        val fx = Fixture()

        val created = fx.useCase.execute(
            CreateSpaceRequest.EventRoom(
                name = "Trip",
                start = start,
                end = end,
                ownerId = "admin-1",
                storageMode = StorageMode.TEMPORARY,
            ),
        )

        val room = created as CreatedSpace.EventRoom
        assertEquals("id-1", room.event.id)
        assertEquals("Trip", room.event.name)
        assertEquals(start, room.event.schedule.start)
        assertEquals(end, room.event.schedule.end)
        assertEquals(end.plus(Duration.ofHours(24)), room.event.schedule.expiresAt)
        assertEquals(Scheduled, room.event.state)
        assertEquals("admin-1", room.event.ownerId)
        assertEquals(StorageMode.TEMPORARY, room.event.storageMode)
        assertEquals(1, fx.events.saveCount)
        assertEquals(room.event, fx.events.findById("id-1"))
        assertEquals(
            EventSpace("id-1", "Trip", room.event.schedule, StorageMode.TEMPORARY),
            room.space,
        )
        assertTrue(fx.provider.policyFor(room.space) is TemporaryPolicy)
    }

    @Test
    fun permanentEventHasNoExpiryAtAll() {
        val fx = Fixture()

        val created = fx.useCase.createEventRoom(
            name = "Archive",
            start = start,
            end = end,
            ownerId = "admin-1",
            storageMode = StorageMode.PERMANENT,
        )

        assertNull(created.event.schedule.expiresAt)
        assertEquals(StorageMode.PERMANENT, created.event.storageMode)
        assertEquals(StorageMode.PERMANENT, created.space.storageMode)
        assertEquals(created.event, fx.events.findById("id-1"))
        assertTrue(fx.provider.policyFor(created.space) is PermanentArchive)
    }

    @Test
    fun eventRejectsEndNotAfterStartAndPersistsNothing() {
        val fx = Fixture()

        expectThrows<IllegalArgumentException> {
            fx.useCase.createEventRoom("Equal", start = start, end = start)
        }
        expectThrows<IllegalArgumentException> {
            fx.useCase.createEventRoom(
                "Backwards",
                start = start,
                end = start.minusSeconds(1),
            )
        }
        expectThrows<IllegalArgumentException> {
            fx.useCase.execute(
                CreateSpaceRequest.EventRoom(
                    name = "PermanentBackwards",
                    start = start,
                    end = start,
                    storageMode = StorageMode.PERMANENT,
                ),
            )
        }

        assertEquals(0, fx.events.saveCount)
        assertTrue(fx.events.findAll().isEmpty())
    }
}
