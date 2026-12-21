package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.InviteCode
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.repository.EventRepository
import com.example.ortakgaleri.domain.repository.InviteCodeRepository
import com.example.ortakgaleri.domain.repository.MemberRepository
import com.example.ortakgaleri.domain.strategy.AccessAction
import com.example.ortakgaleri.domain.strategy.AccessControlPolicy
import com.example.ortakgaleri.domain.strategy.AccessDeniedException

/**
 * Admin-only revocation of an event invite code (US-Y2, §10).
 *
 * Marks the record revoked and clears `Event.inviteCode` when it points at the
 * revoked code. Revocation is idempotent; any later validation is rejected.
 */
class RevokeInviteCodeUseCase(
    private val clock: Clock,
    private val eventRepository: EventRepository,
    private val memberRepository: MemberRepository,
    private val inviteCodeRepository: InviteCodeRepository,
    private val accessControl: AccessControlPolicy = AccessControlPolicy(),
) {

    fun execute(eventId: String, actorId: String, code: String): InviteCode {
        val event = eventRepository.findById(eventId)
            ?: throw IllegalArgumentException("Unknown event: $eventId")
        val role = resolveRole(event, actorId)
        accessControl.require(role, AccessAction.MANAGE_MEMBERS)

        val invite = inviteCodeRepository.findByCode(code)
            ?: throw InvalidInviteCodeException()
        if (invite.eventId != eventId) throw InvalidInviteCodeException()

        val now = clock.now()
        val revoked = if (invite.revokedAt == null) {
            invite.copy(revokedAt = now)
        } else {
            invite
        }
        inviteCodeRepository.save(revoked)
        if (event.inviteCode == code) {
            eventRepository.save(event.copy(inviteCode = null))
        }
        return revoked
    }

    private fun resolveRole(event: Event, actorId: String): Role {
        val memberRole = memberRepository.findById(event.id, actorId)?.role
        return when {
            memberRole != null -> memberRole
            actorId == event.ownerId -> Role.ADMIN
            else -> throw AccessDeniedException(AccessAction.MANAGE_MEMBERS, Role.VIEWER)
        }
    }
}
