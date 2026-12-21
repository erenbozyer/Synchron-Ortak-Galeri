package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.model.EventSpace
import com.example.ortakgaleri.domain.model.FolderSpace
import com.example.ortakgaleri.domain.model.Space
import com.example.ortakgaleri.domain.state.Ended
import com.example.ortakgaleri.domain.state.EventState
import com.example.ortakgaleri.domain.state.Expired
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant

class StoragePolicyTest {

    private val temporary = TemporaryPolicy()
    private val permanent = PermanentArchive()

    private val start: Instant = Instant.parse("2026-05-10T09:00:00Z")
    private val end: Instant = start.plus(Duration.ofHours(4))
    private val folder: Space = FolderSpace(id = "f1", name = "Family")
    private val temporaryEventSchedule = EventSchedule(
        start = start,
        end = end,
        expiresAt = temporary.eventExpiresAt(end),
    )
    private val permanentEventSchedule = EventSchedule(
        start = start,
        end = end,
        expiresAt = permanent.eventExpiresAt(end),
    )
    private val temporaryEvent: Space = EventSpace("e1", "Trip", temporaryEventSchedule)
    private val permanentEvent: Space = EventSpace("e2", "Archive", permanentEventSchedule)

    @Test
    fun bucketNamesIdentifyStorageModes() {
        assertEquals("temporary", temporary.bucket)
        assertEquals("permanent", permanent.bucket)
    }

    @Test
    fun temporaryPolicyFolderExpires72HoursAfterUpload() {
        val uploadedAt = Instant.parse("2026-05-01T12:00:00Z")

        val expiry = temporary.expiresAt(uploadedAt, folder)

        assertEquals(uploadedAt.plus(Duration.ofHours(72)), expiry)
        assertEquals(Duration.ofHours(72), Duration.between(uploadedAt, expiry))
    }

    @Test
    fun temporaryPolicyEventExpires24HoursAfterEventEnd() {
        val uploadedEarly = start.minus(Duration.ofDays(3))
        val uploadedLate = end.minusSeconds(1)

        assertEquals(end.plus(Duration.ofHours(24)), temporary.expiresAt(uploadedEarly, temporaryEvent))
        assertEquals(end.plus(Duration.ofHours(24)), temporary.expiresAt(uploadedLate, temporaryEvent))
        assertEquals(end.plus(Duration.ofHours(24)), temporaryEventSchedule.expiresAt)
    }

    @Test
    fun temporaryPolicyBuildsEventScheduleWithPolicyDerivedExpiry() {
        val schedule = temporary.newEventSchedule(start, end)

        assertEquals(end.plus(Duration.ofHours(24)), schedule.expiresAt)
        assertEquals(
            schedule.expiresAt,
            temporary.expiresAt(start, EventSpace("e1", "Trip", schedule)),
        )
    }

    @Test
    fun permanentArchiveNeverExpiresAnything() {
        val uploadedAt = Instant.parse("2020-01-01T00:00:00Z")

        assertNull(permanent.expiresAt(uploadedAt, folder))
        assertNull(permanent.expiresAt(uploadedAt, permanentEvent))
        assertNull(permanent.eventExpiresAt(end))
        assertNull(permanentEventSchedule.expiresAt)
    }

    @Test
    fun permanentArchiveEventScheduleNeverBecomesExpired() {
        val farFuture = end.plus(Duration.ofDays(3650))

        val state = EventState.resolve(farFuture, permanentEventSchedule)

        assertEquals(Ended, state)
        assertEquals(Ended, Ended.advance(farFuture, permanentEventSchedule))
        // Even at a hypothetical expired instant, the schedule has no expiry (K-1).
        assertNull(permanent.expiresAt(start, EventSpace("e2", "Archive", EventSchedule(start, end, null))))
    }

    @Test
    fun temporaryPolicyEventBecomesExpiredAtItsPolicyDerivedExpiry() {
        val schedule = temporary.newEventSchedule(start, end)
        val expiry = schedule.expiresAt!!
        val event = EventSpace("e1", "Trip", schedule)

        assertEquals(expiry, temporary.expiresAt(start, event))
        assertEquals(Expired, EventState.resolve(expiry, schedule))
        assertEquals(Ended, EventState.resolve(expiry.minusNanos(1), schedule))
    }
}
