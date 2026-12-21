package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.InviteCode
import com.example.ortakgaleri.domain.model.Member
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.repository.EventRepository
import com.example.ortakgaleri.domain.repository.InviteCodeRepository
import com.example.ortakgaleri.domain.repository.MemberRepository
import com.example.ortakgaleri.domain.strategy.InviteCodePolicy

/** Joining an event room with an invite code (US-M1 / UC9). */
data class JoinEventRequest(
    val code: String,
    val memberId: String,
    val displayName: String,
    val isGuest: Boolean = true,
)

data class JoinResult(
    val event: Event,
    val member: Member,
    val inviteCode: InviteCode,
)

/**
 * Validates an invite code and adds the joining member.
 *
 * A code is accepted only when the record exists, the event still points at
 * it, it is not expired/revoked/exhausted/locked, the event has not reached
 * `Ended` or `Expired`, and the granted role is not `ADMIN`. Every rejected
 * attempt against a known code records a failed attempt (locking after
 * [InviteCodePolicy.MAX_FAILED_ATTEMPTS]) and throws the same
 * [InvalidInviteCodeException].
 */
class ValidateInviteCodeUseCase(
    private val clock: Clock,
    private val eventRepository: EventRepository,
    private val memberRepository: MemberRepository,
    private val inviteCodeRepository: InviteCodeRepository,
) {

    fun execute(request: JoinEventRequest): JoinResult {
        val now = clock.now()
        val invite = inviteCodeRepository.findByCode(request.code)
            ?: throw InvalidInviteCodeException()
        val event = eventRepository.findById(invite.eventId)
        if (event == null) {
            recordFailure(invite, now)
            throw InvalidInviteCodeException()
        }
        if (event.inviteCode != invite.code) {
            recordFailure(invite, now)
            throw InvalidInviteCodeException()
        }
        if (invite.isLocked(now)) {
            throw InvalidInviteCodeException()
        }
        if (!invite.isUsable(now) || invite.role == com.example.ortakgaleri.domain.model.Role.ADMIN) {
            recordFailure(invite, now)
            throw InvalidInviteCodeException()
        }
        if (event.state.advance(now, event.schedule).isFinished()) {
            recordFailure(invite, now)
            throw InvalidInviteCodeException()
        }

        val updated = InviteCodePolicy.onSuccessfulUse(invite)
        inviteCodeRepository.save(updated)
        val member = Member(
            id = request.memberId,
            displayName = request.displayName,
            role = invite.role,
            isGuest = request.isGuest,
        )
        memberRepository.add(event.id, member)
        return JoinResult(event = event, member = member, inviteCode = updated)
    }

    private fun recordFailure(invite: InviteCode, now: java.time.Instant) {
        if (!invite.isLocked(now)) {
            inviteCodeRepository.save(InviteCodePolicy.onFailedAttempt(invite, now))
        }
    }
}
