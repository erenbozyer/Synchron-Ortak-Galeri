package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.model.MediaItem
import com.example.ortakgaleri.domain.state.Ended
import com.example.ortakgaleri.domain.state.Expired
import com.example.ortakgaleri.domain.state.Scheduled
import com.example.ortakgaleri.domain.strategy.TemporaryPolicy
import com.example.ortakgaleri.domain.testing.FakeEventRepository
import com.example.ortakgaleri.domain.testing.FakeMediaRepository
import com.example.ortakgaleri.domain.testing.FakeMediaStorage
import com.example.ortakgaleri.domain.testing.FixedClock
import com.example.ortakgaleri.domain.testing.RecordingEventNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class ReconcileEventsUseCaseTest {

    private val start: Instant = Instant.parse("2026-08-01T10:00:00Z")
    private val end: Instant = start.plus(Duration.ofHours(2))
    private val temporarySchedule = EventSchedule(start = start, end = end, expiresAt = end.plus(Duration.ofHours(24)))
    private val permanentSchedule = EventSchedule(start = start, end = end, expiresAt = null)

    private data class Fixture(
        val clock: FixedClock,
        val eventRepository: FakeEventRepository,
        val mediaRepository: FakeMediaRepository,
        val storage: FakeMediaStorage,
        val notifier: RecordingEventNotifier,
        val useCase: ReconcileEventsUseCase,
    )

    private fun fixture(now: Instant, events: List<Event>): Fixture {
        val clock = FixedClock(now)
        val eventRepository = FakeEventRepository(events)
        val mediaRepository = FakeMediaRepository()
        val storage = FakeMediaStorage()
        val notifier = RecordingEventNotifier()
        val sweeper = ExpireSweeper(clock, mediaRepository, storage, TemporaryPolicy())
        val lifecycle = EventLifecycleService(clock, eventRepository, notifier, sweeper)
        return Fixture(clock, eventRepository, mediaRepository, storage, notifier, ReconcileEventsUseCase(eventRepository, lifecycle))
    }

    @Test
    fun firstOpenAfterDeviceOffReconcilesExpiredAndEndedAndSweepsExpiredMedia() {
        val fx = fixture(
            now = end.plus(Duration.ofHours(25)),
            events = listOf(
                Event("e1", "Trip", temporarySchedule, state = Scheduled),
                Event("e2", "Wedding", permanentSchedule, state = Scheduled),
            ),
        )
        fx.mediaRepository.save(
            MediaItem(
                id = "m1",
                name = "a.jpg",
                sizeBytes = 10L,
                storageKey = "k/m1",
                uploadedAt = start.plusSeconds(10),
                spaceId = "e1",
            ),
            "e1",
        )
        fx.storage.upload("k/m1", byteArrayOf(4, 5))

        val result = fx.useCase.reconcile().associateBy { it.id }

        assertEquals(2, result.size)
        assertEquals(Expired, result.getValue("e1").state)
        assertEquals(Ended, result.getValue("e2").state)
        assertEquals(Expired, fx.eventRepository.findById("e1")!!.state)
        assertEquals(Ended, fx.eventRepository.findById("e2")!!.state)
        assertEquals(2, fx.eventRepository.saveCount)
        assertEquals(2, fx.notifier.notifications.size)
        assertTrue(
            fx.notifier.notifications.any {
                it.event.id == "e1" && it.previous == Scheduled && it.current == Expired
            },
        )
        assertTrue(
            fx.notifier.notifications.any {
                it.event.id == "e2" && it.previous == Scheduled && it.current == Ended
            },
        )
        assertFalse(fx.storage.exists("k/m1"))
        assertNull(fx.mediaRepository.findById("m1"))
    }

    @Test
    fun reconcileBeforeAnyTransitionChangesNothing() {
        val fx = fixture(
            now = start.minus(Duration.ofHours(1)),
            events = listOf(
                Event("e1", "Trip", temporarySchedule, state = Scheduled),
                Event("e2", "Wedding", permanentSchedule, state = Scheduled),
            ),
        )

        val result = fx.useCase.reconcile()

        assertEquals(listOf(Scheduled, Scheduled), result.map { it.state })
        assertEquals(0, fx.eventRepository.saveCount)
        assertTrue(fx.notifier.notifications.isEmpty())
    }

    @Test
    fun reconcileSingleEventLeavesOtherEventsUntouched() {
        val fx = fixture(
            now = end.plus(Duration.ofHours(1)),
            events = listOf(
                Event("e1", "Trip", temporarySchedule, state = Scheduled),
                Event("e2", "Dinner", temporarySchedule, state = Scheduled),
            ),
        )

        val reconciled = fx.useCase.reconcile("e2")

        assertNotNull(reconciled)
        assertEquals(Ended, reconciled!!.state)
        assertEquals(Scheduled, fx.eventRepository.findById("e1")!!.state)
        assertEquals(Ended, fx.eventRepository.findById("e2")!!.state)
        assertEquals(1, fx.eventRepository.saveCount)
        assertEquals(1, fx.notifier.notifications.size)
        assertEquals("e2", fx.notifier.notifications.single().event.id)
    }

    @Test
    fun reconcileMissingEventReturnsNullAndNoEventsReturnsEmpty() {
        val fxEmpty = fixture(now = start, events = emptyList())
        assertTrue(fxEmpty.useCase.reconcile().isEmpty())
        assertNull(fxEmpty.useCase.reconcile("missing"))
        assertEquals(0, fxEmpty.eventRepository.saveCount)
    }
}
