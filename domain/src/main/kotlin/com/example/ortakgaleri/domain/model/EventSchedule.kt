package com.example.ortakgaleri.domain.model

import java.time.Instant

/**
 * Time window of an event room.
 *
 * @property expiresAt when the room's content becomes inaccessible and eligible for
 * deletion according to [com.example.ortakgaleri.domain.strategy.StoragePolicy].
 * `null` means "never deleted" (permanent archive, K-1).
 */
data class EventSchedule(
    val start: Instant,
    val end: Instant,
    val expiresAt: Instant? = null,
) {

    init {
        require(end.isAfter(start)) { "Event end ($end) must be after start ($start)" }
        require(expiresAt == null || !expiresAt.isBefore(end)) {
            "Event expiresAt ($expiresAt) must not be before end ($end)"
        }
    }

    /** True at and after [expiresAt]; false forever when [expiresAt] is null. */
    fun isExpired(now: Instant): Boolean = expiresAt != null && !now.isBefore(expiresAt)

    /** Start is inclusive. */
    fun isStarted(now: Instant): Boolean = !now.isBefore(start)

    /** End is inclusive. */
    fun isEnded(now: Instant): Boolean = !now.isBefore(end)
}
