package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.model.EventSpace
import com.example.ortakgaleri.domain.model.FolderSpace
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.model.Space
import com.example.ortakgaleri.domain.strategy.PermanentArchive
import com.example.ortakgaleri.domain.strategy.StoragePolicy
import com.example.ortakgaleri.domain.strategy.TemporaryPolicy
import com.example.ortakgaleri.domain.testing.FakeMediaRepository
import com.example.ortakgaleri.domain.testing.FakeMediaStorage
import com.example.ortakgaleri.domain.testing.FixedClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class ExpireSweeperTest {

    private val t0: Instant = Instant.parse("2026-09-01T08:00:00Z")
    private val folder = FolderSpace("f1", "Family")
    private val eventStart: Instant = t0
    private val eventEnd: Instant = t0.plus(Duration.ofHours(3))
    private val eventSchedule = EventSchedule(
        start = eventStart,
        end = eventEnd,
        expiresAt = eventEnd.plus(Duration.ofHours(24)),
    )
    private val eventSpace = EventSpace("e1", "Trip", eventSchedule)

    private fun addMedia(
        repository: FakeMediaRepository,
        storage: FakeMediaStorage,
        id: String,
        spaceId: String,
        uploadedAt: Instant,
        storageKey: String = "k/$id",
        thumbnailKey: String? = null,
    ) {
        repository.save(
            MediaItem(
                id = id,
                name = "$id.jpg",
                sizeBytes = 32L,
                storageKey = storageKey,
                thumbnailKey = thumbnailKey,
                uploadedAt = uploadedAt,
                spaceId = spaceId,
            ),
            spaceId,
        )
        storage.upload(storageKey, byteArrayOf(1, 2))
        if (thumbnailKey != null) storage.upload(thumbnailKey, byteArrayOf(3))
    }

    private fun sweeper(
        now: Instant,
        policy: StoragePolicy,
        repository: FakeMediaRepository,
        storage: FakeMediaStorage,
    ) = ExpireSweeper(FixedClock(now), repository, storage, policy)

    @Test
    fun folderMediaExpiresExactly72HoursAfterUpload() {
        val repository = FakeMediaRepository()
        val storage = FakeMediaStorage()
        val uploadedAt = t0
        addMedia(repository, storage, "m1", folder.id, uploadedAt)

        val justBefore = sweeper(uploadedAt.plus(Duration.ofHours(72)).minusNanos(1), TemporaryPolicy(), repository, storage)
        assertEquals(0, justBefore.sweep(folder))
        assertTrue(storage.exists("k/m1"))
        assertNotNull(repository.findById("m1"))

        val atBoundary = sweeper(uploadedAt.plus(Duration.ofHours(72)), TemporaryPolicy(), repository, storage)
        assertEquals(1, atBoundary.sweep(folder))
        assertFalse(storage.exists("k/m1"))
        assertNull(repository.findById("m1"))
        assertEquals(listOf("k/m1"), storage.deletedKeys)
    }

    @Test
    fun eventMediaExpiresExactly24HoursAfterEventEnd() {
        val repository = FakeMediaRepository()
        val storage = FakeMediaStorage()
        val uploadedAt = eventStart.plus(Duration.ofHours(1))
        addMedia(repository, storage, "m1", eventSpace.id, uploadedAt)

        val justBefore = sweeper(eventEnd.plus(Duration.ofHours(24)).minusNanos(1), TemporaryPolicy(), repository, storage)
        assertEquals(0, justBefore.sweep(eventSpace))
        assertTrue(storage.exists("k/m1"))

        val atBoundary = sweeper(eventEnd.plus(Duration.ofHours(24)), TemporaryPolicy(), repository, storage)
        assertEquals(1, atBoundary.sweep(eventSpace))
        assertFalse(storage.exists("k/m1"))
        assertNull(repository.findById("m1"))
    }

    @Test
    fun onlyExpiredMediaIsDeleted() {
        val repository = FakeMediaRepository()
        val storage = FakeMediaStorage()
        addMedia(repository, storage, "old", folder.id, uploadedAt = t0)
        addMedia(repository, storage, "young", folder.id, uploadedAt = t0.plus(Duration.ofHours(50)))
        val sweeper = sweeper(t0.plus(Duration.ofHours(72)), TemporaryPolicy(), repository, storage)

        assertEquals(1, sweeper.sweep(folder))

        assertNull(repository.findById("old"))
        assertFalse(storage.exists("k/old"))
        assertNotNull(repository.findById("young"))
        assertTrue(storage.exists("k/young"))
        assertEquals(0, sweeper.sweep(folder))
    }

    @Test
    fun permanentArchiveNeverDeletesMediaInFolderOrEvent() {
        val repository = FakeMediaRepository()
        val storage = FakeMediaStorage()
        val permanentEventSchedule = EventSchedule(eventStart, eventEnd, expiresAt = null)
        val permanentEvent = EventSpace("e2", "Archive", permanentEventSchedule)
        addMedia(repository, storage, "folder-media", folder.id, uploadedAt = t0)
        addMedia(repository, storage, "event-media", permanentEvent.id, uploadedAt = eventStart.plus(Duration.ofHours(1)))
        val sweeper = sweeper(t0.plus(Duration.ofDays(10_000)), PermanentArchive(), repository, storage)

        assertEquals(0, sweeper.sweepAll(listOf(folder, permanentEvent)))

        assertNotNull(repository.findById("folder-media"))
        assertNotNull(repository.findById("event-media"))
        assertTrue(storage.exists("k/folder-media"))
        assertTrue(storage.exists("k/event-media"))
        assertTrue(storage.deletedKeys.isEmpty())
    }

    @Test
    fun sweepAllDeletesExpiredMediaAcrossSpaces() {
        val repository = FakeMediaRepository()
        val storage = FakeMediaStorage()
        addMedia(repository, storage, "folder-media", folder.id, uploadedAt = t0)
        addMedia(repository, storage, "event-media", eventSpace.id, uploadedAt = eventStart.plus(Duration.ofHours(1)))
        // Folder TTL is 72h after upload; event TTL is end+24h, so at t0+72h both are expired.
        val sweeper = sweeper(t0.plus(Duration.ofHours(72)), TemporaryPolicy(), repository, storage)

        assertEquals(2, sweeper.sweepAll(listOf(folder, eventSpace)))

        assertEquals(0, repository.size())
        assertFalse(storage.exists("k/folder-media"))
        assertFalse(storage.exists("k/event-media"))
    }

    @Test
    fun thumbnailIsDeletedTogetherWithOriginal() {
        val repository = FakeMediaRepository()
        val storage = FakeMediaStorage()
        addMedia(repository, storage, "m1", folder.id, uploadedAt = t0, thumbnailKey = "t/m1")
        val sweeper = sweeper(t0.plus(Duration.ofHours(72)), TemporaryPolicy(), repository, storage)

        assertEquals(1, sweeper.sweep(folder))

        assertFalse(storage.exists("k/m1"))
        assertFalse(storage.exists("t/m1"))
        assertEquals(listOf("k/m1", "t/m1"), storage.deletedKeys)
    }

    @Test
    fun sweepOnlyTouchesRequestedSpace() {
        val repository = FakeMediaRepository()
        val storage = FakeMediaStorage()
        val otherFolder: Space = FolderSpace("f2", "Work")
        addMedia(repository, storage, "m1", folder.id, uploadedAt = t0)
        addMedia(repository, storage, "m2", otherFolder.id, uploadedAt = t0)
        val sweeper = sweeper(t0.plus(Duration.ofHours(100)), TemporaryPolicy(), repository, storage)

        assertEquals(1, sweeper.sweep(folder))

        assertNull(repository.findById("m1"))
        assertNotNull(repository.findById("m2"))
        assertTrue(storage.exists("k/m2"))
    }
}
