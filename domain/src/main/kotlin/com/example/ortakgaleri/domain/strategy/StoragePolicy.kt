package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.model.Space
import java.time.Instant

/**
 * Strategy pattern for the two storage modes.
 *
 * K-1: [expiresAt] is the SINGLE authority that decides when a stored file may be
 * deleted. Event states never delete; [com.example.ortakgaleri.domain.usecase.ExpireSweeper]
 * only asks this policy.
 */
interface StoragePolicy {
    /** Logical storage bucket name used by the backend. */
    val bucket: String

    /**
     * Instant at or after which the file stored at [uploadedAt] in [space] is
     * expired and may be deleted. `null` means the file is never deleted.
     */
    fun expiresAt(uploadedAt: Instant, space: Space): Instant?

    /**
     * Expiry instant for a room ending at [end]. Used when building an
     * [EventSchedule] so that `schedule.expiresAt` is derived from the same policy.
     */
    fun eventExpiresAt(end: Instant): Instant?
}

/**
 * Builds an [EventSchedule] whose `expiresAt` is derived from this policy (K-1).
 */
fun StoragePolicy.newEventSchedule(start: Instant, end: Instant): EventSchedule =
    EventSchedule(start = start, end = end, expiresAt = eventExpiresAt(end))
