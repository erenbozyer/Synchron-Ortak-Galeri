package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.model.GuestSession
import com.example.ortakgaleri.domain.model.Member
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.state.Active
import com.example.ortakgaleri.domain.state.Ended
import com.example.ortakgaleri.domain.state.EventState
import com.example.ortakgaleri.domain.state.Expired
import com.example.ortakgaleri.domain.state.Scheduled
import com.example.ortakgaleri.domain.strategy.GuestSessionPolicy
import com.example.ortakgaleri.domain.testing.FakeEventRepository
import com.example.ortakgaleri.domain.testing.FakeGuestSessionRepository
import com.example.ortakgaleri.domain.testing.FakeMemberRepository
import com.example.ortakgaleri.domain.testing.FixedClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class GuestSessionTest {

    private val start: Instant = Instant.parse("2026-12-01T12:00:00Z")
    private val end: Instant = start.plus(Duration.ofHours(3))
    private val expiresAt: Instant = end.plus(Duration.ofHours(24))
    private val now: Instant = start.plus(Duration.ofHours(1))
    private val schedule = EventSchedule(start = start, end = end, expiresAt = expiresAt)
    private val policy = GuestSessionPolicy()

    private fun event(state: EventState = Active, id: String = "e1"): Event = Event(
        id = id,
        name = "Party",
        schedule = schedule,
        state = state,
        ownerId = "admin-1",
    )

    private fun session(
        id: String = "s-guest-1",
        eventId: String = "e1",
        memberId: String = "guest-1",
        issuedAt: Instant = start,
        expiresAt: Instant? = null,
        revokedAt: Instant? = null,
    ): GuestSession = GuestSession(
        sessionId = id,
        eventId = eventId,
        memberId = memberId,
        issuedAt = issuedAt,
        expiresAt = expiresAt,
        revokedAt = revokedAt,
    )

    private class Fixture(
        val clock: FixedClock,
        val events: FakeEventRepository,
        val members: FakeMemberRepository,
        val sessions: FakeGuestSessionRepository,
        val useCase: InvalidateGuestSessionsUseCase,
    )

    private fun fixture(now: Instant, event: Event = event()): Fixture {
        val clock = FixedClock(now)
        val events = FakeEventRepository(listOf(event))
        val members = FakeMemberRepository().apply {
            add("e1", Member("admin-1", "Admin", Role.ADMIN, isGuest = false))
            add("e1", Member("guest-1", "Guest 1", Role.UPLOADER, isGuest = true))
            add("e1", Member("guest-2", "Guest 2", Role.VIEWER, isGuest = true))
        }
        val sessions = FakeGuestSessionRepository().apply {
            save(session(id = "s1", memberId = "guest-1"))
            save(session(id = "s2", memberId = "guest-2", eventId = "e1"))
            save(session(id = "s-other", eventId = "e2", memberId = "guest-x"))
        }
        val useCase = InvalidateGuestSessionsUseCase(clock, events, members, sessions)
        return Fixture(clock, events, members, sessions, useCase)
    }

    @Test
    fun runningEventAllowsItsGuestSessionAndRejectsForeignOrExpiredSessions() {
        val active = event(state = Active)
        val own = session()
        val foreign = session(id = "s-foreign", eventId = "e2")
        val expiredTtl = session(id = "s-ttl", expiresAt = now)

        assertTrue(policy.canAccess(own, active, now))
        assertFalse(policy.isEventAccessClosed(active, now))

        assertFalse(policy.canAccess(foreign, active, now))
        assertFalse(policy.canAccess(expiredTtl, active, now))
        assertFalse(policy.canAccess(own.copy(revokedAt = now.minusSeconds(1)), active, now))
    }

    @Test
    fun scheduledEventIsNotClosedForGuestAccessRule() {
        val scheduled = event(state = Scheduled)

        assertFalse(policy.isEventAccessClosed(scheduled, start.minusSeconds(1)))
        assertTrue(policy.canAccess(session(), scheduled, start.minusSeconds(1)))

        // A guest session still becomes invalid once the room itself ends.
        assertEquals(Ended, EventState.resolve(end, schedule))
        assertTrue(policy.isEventAccessClosed(scheduled, end))
    }

    @Test
    fun endedRoomStillAllowsNonGuestDownloadButGuestAccessIsClosed() {
        val endedRoom = event(state = Active)

        // Room capability remains: Ended.canDownload() is true.
        val stateAtEnd = EventState.resolve(end, schedule)
        assertEquals(Ended, stateAtEnd)
        assertTrue(stateAtEnd.canDownload())

        // Guest access closes separately at the same instant.
        assertTrue(policy.isEventAccessClosed(endedRoom, end))
        assertFalse(policy.canAccess(session(), endedRoom, end))
        assertTrue(policy.shouldInvalidate(session(), endedRoom, end))
    }

    @Test
    fun expiredRoomAlsoClosesGuestAccess() {
        val active = event(state = Active)

        assertEquals(Expired, EventState.resolve(expiresAt, schedule))
        assertTrue(policy.isEventAccessClosed(active, expiresAt))
        assertFalse(policy.canAccess(session(), active, expiresAt))
    }

    @Test
    fun invalidateDuringRunningEventChangesNothing() {
        val fx = fixture(now = now)

        val result = fx.useCase.execute("e1")

        assertFalse(result.closed)
        assertEquals(0, result.revokedSessions)
        assertEquals(0, result.removedMembers)
        assertNull(fx.sessions.findById("s1")!!.revokedAt)
        assertNotNull(fx.members.findById("e1", "guest-1"))
        assertNotNull(fx.members.findById("e1", "guest-2"))
        assertNotNull(fx.members.findById("e1", "admin-1"))
    }

    @Test
    fun eventEndRevokesGuestSessionsAndRemovesOnlyGuests() {
        val fx = fixture(now = end)

        val result = fx.useCase.execute("e1")

        assertTrue(result.closed)
        assertEquals(2, result.revokedSessions)
        assertEquals(2, result.removedMembers)
        assertEquals(end, fx.sessions.findById("s1")!!.revokedAt)
        assertEquals(end, fx.sessions.findById("s2")!!.revokedAt)
        assertNull(fx.sessions.findById("s-other")!!.revokedAt)
        assertNull(fx.members.findById("e1", "guest-1"))
        assertNull(fx.members.findById("e1", "guest-2"))
        assertNotNull(fx.members.findById("e1", "admin-1"))
        assertFalse(policy.canAccess(fx.sessions.findById("s1")!!, event(), end))
    }

    @Test
    fun invalidateAtExpiryClosesSessionsAndIsIdempotent() {
        val fx = fixture(now = expiresAt)

        val first = fx.useCase.execute("e1")
        val second = fx.useCase.execute("e1")

        assertTrue(first.closed)
        assertEquals(2, first.revokedSessions)
        assertEquals(2, first.removedMembers)
        assertTrue(second.closed)
        assertEquals(0, second.revokedSessions)
        assertEquals(0, second.removedMembers)
        assertEquals(expiresAt, fx.sessions.findById("s1")!!.revokedAt)
    }
}
