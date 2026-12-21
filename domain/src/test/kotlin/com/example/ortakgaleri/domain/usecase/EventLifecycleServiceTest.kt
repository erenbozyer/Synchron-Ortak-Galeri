package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.state.Active
import com.example.ortakgaleri.domain.state.Ended
import com.example.ortakgaleri.domain.state.EventState
import com.example.ortakgaleri.domain.state.Expired
import com.example.ortakgaleri.domain.state.Scheduled
import com.example.ortakgaleri.domain.strategy.PermanentArchive
import com.example.ortakgaleri.domain.strategy.StoragePolicy
import com.example.ortakgaleri.domain.strategy.TemporaryPolicy
import com.example.ortakgaleri.domain.testing.FakeEventRepository
import com.example.ortakgaleri.domain.testing.FakeMediaRepository
import com.example.ortakgaleri.domain.testing.FakeMediaStorage
import com.example.ortakgaleri.domain.testing.FixedClock
import com.example.ortakgaleri.domain.testing.RecordingEventNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class EventLifecycleServiceTest {

    private val start: Instant = Instant.parse("2026-07-01T09:00:00Z")
    private val end: Instant = start.plus(Duration.ofHours(2))
    private val expiresAt: Instant = end.plus(Duration.ofHours(24))
    private val temporarySchedule = EventSchedule(start = start, end = end, expiresAt = expiresAt)
    private val permanentSchedule = EventSchedule(start = start, end = end, expiresAt = null)

    private data class Fixture(
        val clock: FixedClock,
        val eventRepository: FakeEventRepository,
        val notifier: RecordingEventNotifier,
        val mediaRepository: FakeMediaRepository,
        val storage: FakeMediaStorage,
        val sweeper: ExpireSweeper,
        val service: EventLifecycleService,
    )

    private fun fixture(
        now: Instant,
        policy: StoragePolicy = TemporaryPolicy(),
    ): Fixture {
        val clock = FixedClock(now)
        val eventRepository = FakeEventRepository()
        val notifier = RecordingEventNotifier()
        val mediaRepository = FakeMediaRepository()
        val storage = FakeMediaStorage()
        val sweeper = ExpireSweeper(clock, mediaRepository, storage, policy)
        val service = EventLifecycleService(clock, eventRepository, notifier, sweeper)
        return Fixture(clock, eventRepository, notifier, mediaRepository, storage, sweeper, service)
    }

    private fun event(
        id: String = "e1",
        schedule: EventSchedule,
        state: EventState = Scheduled,
        name: String = "Trip",
    ): Event = Event(id = id, name = name, schedule = schedule, state = state)

    private fun addMedia(
        fixture: Fixture,
        id: String = "m1",
        spaceId: String = "e1",
        uploadedAt: Instant = start.plusSeconds(60),
        storageKey: String = "k/$id",
        thumbnailKey: String? = null,
    ) {
        fixture.mediaRepository.save(
            MediaItem(
                id = id,
                name = "$id.jpg",
                sizeBytes = 16L,
                storageKey = storageKey,
                thumbnailKey = thumbnailKey,
                uploadedAt = uploadedAt,
                spaceId = spaceId,
            ),
            spaceId,
        )
        fixture.storage.upload(storageKey, byteArrayOf(1, 2, 3))
        if (thumbnailKey != null) fixture.storage.upload(thumbnailKey, byteArrayOf(9))
    }

    @Test
    fun syncBeforeStartDoesNotPersistOrNotify() {
        val fx = fixture(now = start.minus(Duration.ofHours(1)))
        val scheduled = event(schedule = temporarySchedule)

        val result = fx.service.sync(scheduled)

        assertEquals(Scheduled, result.state)
        assertEquals(0, fx.eventRepository.saveCount)
        assertTrue(fx.notifier.notifications.isEmpty())
    }

    @Test
    fun syncAtStartBoundaryActivatesPersistsAndNotifies() {
        val fx = fixture(now = start)
        val scheduled = event(schedule = temporarySchedule)

        val result = fx.service.sync(scheduled)

        assertEquals(Active, result.state)
        assertEquals(Active, fx.eventRepository.findById("e1")!!.state)
        assertEquals(1, fx.eventRepository.saveCount)
        assertEquals(1, fx.notifier.notifications.size)
        with(fx.notifier.notifications.single()) {
            assertEquals("e1", event.id)
            assertEquals(Scheduled, previous)
            assertEquals(Active, current)
        }
    }

    @Test
    fun syncAtEndBoundaryEndsPersistsAndNotifies() {
        val fx = fixture(now = end)
        val active = event(schedule = temporarySchedule, state = Active)

        val result = fx.service.sync(active)

        assertEquals(Ended, result.state)
        assertEquals(Ended, fx.eventRepository.findById("e1")!!.state)
        assertEquals(1, fx.notifier.notifications.size)
        with(fx.notifier.notifications.single()) {
            assertEquals(Active, previous)
            assertEquals(Ended, current)
        }
    }

    @Test
    fun syncAtExpiryBoundaryExpiresAndDeletesExpiredMedia() {
        val fx = fixture(now = expiresAt)
        addMedia(fx, storageKey = "k/m1", thumbnailKey = "t/m1")
        val ended = event(schedule = temporarySchedule, state = Ended)

        val result = fx.service.sync(ended)

        assertEquals(Expired, result.state)
        assertEquals(Expired, fx.eventRepository.findById("e1")!!.state)
        assertEquals(1, fx.notifier.notifications.size)
        with(fx.notifier.notifications.single()) {
            assertEquals(Ended, previous)
            assertEquals(Expired, current)
        }
        assertNull(fx.mediaRepository.findById("m1"))
        assertFalse(fx.storage.exists("k/m1"))
        assertFalse(fx.storage.exists("t/m1"))
        assertTrue(fx.storage.deletedKeys.containsAll(listOf("k/m1", "t/m1")))
    }

    @Test
    fun offlineDeviceJumpsFromScheduledToExpiredAndSweepsMedia() {
        val fx = fixture(now = expiresAt.plus(Duration.ofDays(3)))
        addMedia(fx)
        val scheduled = event(schedule = temporarySchedule)

        val result = fx.service.sync(scheduled)

        assertEquals(Expired, result.state)
        assertEquals(Expired, fx.eventRepository.findById("e1")!!.state)
        assertEquals(1, fx.notifier.notifications.size)
        with(fx.notifier.notifications.single()) {
            assertEquals(Scheduled, previous)
            assertEquals(Expired, current)
        }
        assertNull(fx.mediaRepository.findById("m1"))
        assertFalse(fx.storage.exists("k/m1"))
    }

    @Test
    fun permanentArchiveEventEndsButNeverExpiresOrDeletesMedia() {
        val fx = fixture(now = end.plus(Duration.ofDays(4000)), policy = PermanentArchive())
        addMedia(fx)
        val active = event(schedule = permanentSchedule, state = Active)

        val ended = fx.service.sync(active)

        assertEquals(Ended, ended.state)
        assertEquals(Ended, fx.eventRepository.findById("e1")!!.state)
        assertEquals(1, fx.notifier.notifications.size)
        with(fx.notifier.notifications.single()) {
            assertEquals(Active, previous)
            assertEquals(Ended, current)
        }
        assertTrue(fx.storage.exists("k/m1"))
        assertEquals("m1", fx.mediaRepository.findById("m1")?.id)

        val later = fx.service.sync(ended)
        assertEquals(Ended, later.state)
        assertEquals(1, fx.notifier.notifications.size)
        assertEquals(1, fx.eventRepository.saveCount)
        assertTrue(fx.storage.exists("k/m1"))
        assertEquals("m1", fx.mediaRepository.findById("m1")?.id)
    }

    @Test
    fun currentStateIsPureAndHasNoSideEffects() {
        val fx = fixture(now = start)
        addMedia(fx)
        val scheduled = event(schedule = temporarySchedule)

        val state = fx.service.currentState(scheduled)

        assertEquals(Active, state)
        assertEquals(Scheduled, scheduled.state)
        assertEquals(0, fx.eventRepository.saveCount)
        assertTrue(fx.notifier.notifications.isEmpty())
        assertTrue(fx.storage.exists("k/m1"))
    }

    @Test
    fun repeatedSyncWithoutTransitionDoesNotPersistOrNotifyAgain() {
        val fx = fixture(now = start.plusSeconds(5))
        val scheduled = event(schedule = temporarySchedule)

        val active = fx.service.sync(scheduled)
        val again = fx.service.sync(active)

        assertEquals(Active, active.state)
        assertEquals(Active, again.state)
        assertEquals(1, fx.eventRepository.saveCount)
        assertEquals(1, fx.notifier.notifications.size)
    }

    @Test
    fun alreadyExpiredEventStillSweepsMediaWithoutDuplicateNotification() {
        val fx = fixture(now = expiresAt.plusSeconds(1))
        addMedia(fx)
        val expired = event(schedule = temporarySchedule, state = Expired)

        val result = fx.service.sync(expired)

        assertEquals(Expired, result.state)
        assertEquals(0, fx.eventRepository.saveCount)
        assertTrue(fx.notifier.notifications.isEmpty())
        assertNull(fx.mediaRepository.findById("m1"))
        assertFalse(fx.storage.exists("k/m1"))
    }
}
