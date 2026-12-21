package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.repository.EventRepository
import com.example.ortakgaleri.domain.repository.GuestSessionRepository
import com.example.ortakgaleri.domain.repository.MemberRepository
import com.example.ortakgaleri.domain.strategy.GuestSessionPolicy

/** Counts produced when guest access for one event is closed. */
data class GuestSessionInvalidation(
    val eventId: String,
    /** Sessions newly marked revoked by this call. */
    val revokedSessions: Int,
    /** Guest memberships removed from the event room by this call. */
    val removedMembers: Int,
    /** True when the event was `Ended`/`Expired` and guest access was closed. */
    val closed: Boolean,
)

/**
 * Closes guest access when an event reaches `Ended` (or is already `Expired`).
 *
 * Under [GuestSessionPolicy] guest sessions are only valid while the event is
 * running: at `Ended`, non-guest members may still download from the archive via
 * `EventState.Ended.canDownload()`, but every guest session is revoked and guest
 * memberships are removed, so guests cannot use the ended room. During
 * `Scheduled`/`Active` this is a no-op. File deletion is never performed here
 * (K-1 belongs to [StoragePolicy][com.example.ortakgaleri.domain.strategy.StoragePolicy]).
 */
class InvalidateGuestSessionsUseCase(
    private val clock: Clock,
    private val eventRepository: EventRepository,
    private val memberRepository: MemberRepository,
    private val guestSessionRepository: GuestSessionRepository,
    private val policy: GuestSessionPolicy = GuestSessionPolicy(),
) {

    fun execute(eventId: String): GuestSessionInvalidation {
        val event = eventRepository.findById(eventId)
            ?: throw IllegalArgumentException("Unknown event: $eventId")
        return execute(event)
    }

    fun execute(event: Event): GuestSessionInvalidation {
        val now = clock.now()
        if (!policy.isEventAccessClosed(event, now)) {
            return GuestSessionInvalidation(event.id, 0, 0, closed = false)
        }

        var revoked = 0
        for (session in guestSessionRepository.findByEvent(event.id)) {
            if (session.isRevoked()) continue
            val updated = session.copy(revokedAt = now)
            guestSessionRepository.save(updated)
            revoked++
        }

        var removed = 0
        for (member in memberRepository.findBySpace(event.id)) {
            if (member.isGuest) {
                memberRepository.remove(event.id, member.id)
                removed++
            }
        }

        return GuestSessionInvalidation(
            eventId = event.id,
            revokedSessions = revoked,
            removedMembers = removed,
            closed = true,
        )
    }
}
