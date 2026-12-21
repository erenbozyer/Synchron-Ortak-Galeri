package com.example.ortakgaleri.domain.state

import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.testing.expectThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class EventStateTest {

    private val start: Instant = Instant.parse("2026-03-01T10:00:00Z")
    private val end: Instant = start.plus(Duration.ofHours(2))
    private val expiresAt: Instant = end.plus(Duration.ofHours(24))
    private val temporarySchedule = EventSchedule(start = start, end = end, expiresAt = expiresAt)
    private val permanentSchedule = EventSchedule(start = start, end = end, expiresAt = null)

    @Test
    fun capabilitiesDifferPerState() {
        assertFalse(Scheduled.canUpload())
        assertFalse(Scheduled.canDownload())

        assertTrue(Active.canUpload())
        assertTrue(Active.canDownload())

        assertFalse(Ended.canUpload())
        assertTrue(Ended.canDownload())

        assertFalse(Expired.canUpload())
        assertFalse(Expired.canDownload())
    }

    @Test
    fun initialAndResolveUseCanonicalState() {
        assertEquals(Scheduled, EventState.initial())
        assertEquals(Scheduled, EventState.resolve(start.minusNanos(1), temporarySchedule))
        assertEquals(Active, EventState.resolve(start, temporarySchedule))
        assertEquals(Ended, EventState.resolve(end, temporarySchedule))
        assertEquals(Expired, EventState.resolve(expiresAt, temporarySchedule))
    }

    @Test
    fun scheduledStaysScheduledBeforeStartBoundary() {
        assertEquals(Scheduled, Scheduled.advance(start.minusNanos(1), temporarySchedule))
        assertEquals(Scheduled, Scheduled.advance(start.minus(Duration.ofDays(1)), temporarySchedule))
    }

    @Test
    fun scheduledBecomesActiveExactlyAtStart() {
        assertEquals(Active, Scheduled.advance(start, temporarySchedule))
        assertEquals(Active, Scheduled.advance(start.plusNanos(1), temporarySchedule))
    }

    @Test
    fun activeStaysActiveBeforeEndBoundary() {
        assertEquals(Active, Active.advance(start, temporarySchedule))
        assertEquals(Active, Active.advance(end.minusNanos(1), temporarySchedule))
    }

    @Test
    fun activeBecomesEndedExactlyAtEnd() {
        assertEquals(Ended, Active.advance(end, temporarySchedule))
        assertEquals(Ended, Active.advance(end.plusSeconds(1), temporarySchedule))
    }

    @Test
    fun endedStaysEndedBeforeExpiryBoundary() {
        assertEquals(Ended, Ended.advance(end, temporarySchedule))
        assertEquals(Ended, Ended.advance(expiresAt.minusNanos(1), temporarySchedule))
    }

    @Test
    fun endedBecomesExpiredExactlyAtExpiresAt() {
        assertEquals(Expired, Ended.advance(expiresAt, temporarySchedule))
        assertEquals(Expired, Ended.advance(expiresAt.plusNanos(1), temporarySchedule))
    }

    @Test
    fun scheduledGoesDirectlyToEndedAfterEndWhenNoExpiry() {
        assertEquals(Ended, Scheduled.advance(end, permanentSchedule))
    }

    @Test
    fun offlineDeviceCanJumpStraightFromScheduledToExpired() {
        assertEquals(Expired, Scheduled.advance(expiresAt, temporarySchedule))
        assertEquals(Expired, Scheduled.advance(expiresAt.plus(Duration.ofHours(5)), temporarySchedule))
    }

    @Test
    fun activeGoesDirectlyToExpiredWhenClockPassesExpiry() {
        assertEquals(Expired, Active.advance(expiresAt, temporarySchedule))
        assertEquals(Expired, Active.advance(expiresAt.plus(Duration.ofDays(1)), temporarySchedule))
    }

    @Test
    fun expiredIsTerminal() {
        assertEquals(Expired, Expired.advance(start, temporarySchedule))
        assertEquals(Expired, Expired.advance(expiresAt.plus(Duration.ofDays(100)), temporarySchedule))
    }

    @Test
    fun permanentArchiveEventNeverBecomesExpired() {
        val farFuture = end.plus(Duration.ofDays(10_000))

        assertEquals(Active, Scheduled.advance(start, permanentSchedule))
        assertEquals(Ended, Active.advance(farFuture, permanentSchedule))
        assertEquals(Ended, Ended.advance(farFuture, permanentSchedule))
        assertFalse(permanentSchedule.isExpired(farFuture))
    }

    @Test
    fun scheduleBoundaryPredicatesAreInclusive() {
        assertFalse(temporarySchedule.isStarted(start.minusNanos(1)))
        assertTrue(temporarySchedule.isStarted(start))

        assertFalse(temporarySchedule.isEnded(end.minusNanos(1)))
        assertTrue(temporarySchedule.isEnded(end))

        assertFalse(temporarySchedule.isExpired(expiresAt.minusNanos(1)))
        assertTrue(temporarySchedule.isExpired(expiresAt))

        assertFalse(permanentSchedule.isExpired(end.plus(Duration.ofDays(1_000))))
    }

    @Test
    fun scheduleRejectsInvalidWindows() {
        expectThrows<IllegalArgumentException> { EventSchedule(start = start, end = start) }
        expectThrows<IllegalArgumentException> { EventSchedule(start = end, end = start) }
        expectThrows<IllegalArgumentException> {
            EventSchedule(start = start, end = end, expiresAt = end.minusNanos(1))
        }

        // expiresAt == end is structurally valid (no grace period).
        val immediateExpiry = EventSchedule(start = start, end = end, expiresAt = end)
        assertEquals(Expired, Scheduled.advance(end, immediateExpiry))
    }
}
