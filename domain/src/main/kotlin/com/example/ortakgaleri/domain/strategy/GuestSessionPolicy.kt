package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.GuestSession
import java.time.Instant

/**
 * Pure guest-access rule (§10, R7).
 *
 * Deliberate resolution of the apparent tension with `EventState.Ended`:
 *  - `Ended.canDownload() == true` still lets registered members/admin download
 *    from the archive.
 *  - A guest session is bound to the event's *running* lifetime, so it becomes
 *    invalid exactly when the event reaches `Ended` (and stays invalid at
 *    `Expired`). Guest access therefore closes even though the room itself is
 *    still readable by non-guests.
 *
 * K-1 is untouched: this policy never deletes files; deletion remains the sole
 * authority of [StoragePolicy.expiresAt].
 */
class GuestSessionPolicy {

    /** True when the event has reached `Ended` or `Expired` for [now]. */
    fun isEventAccessClosed(event: Event, now: Instant): Boolean =
        event.state.advance(now, event.schedule).isFinished()

    /** A guest may access only its own event, while that event is still running. */
    fun canAccess(session: GuestSession, event: Event, now: Instant): Boolean =
        session.eventId == event.id &&
            session.isActive(now) &&
            !isEventAccessClosed(event, now)

    /** Sessions that must be revoked when the event is closed. */
    fun shouldInvalidate(session: GuestSession, event: Event, now: Instant): Boolean =
        session.eventId == event.id &&
            (session.revokedAt == null) &&
            (session.isExpired(now) || isEventAccessClosed(event, now))
}
