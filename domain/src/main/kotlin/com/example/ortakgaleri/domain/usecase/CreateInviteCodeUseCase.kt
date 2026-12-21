package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.InviteCode
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.port.InviteCodeGenerator
import com.example.ortakgaleri.domain.repository.EventRepository
import com.example.ortakgaleri.domain.repository.InviteCodeRepository
import com.example.ortakgaleri.domain.repository.MemberRepository
import com.example.ortakgaleri.domain.strategy.AccessAction
import com.example.ortakgaleri.domain.strategy.AccessControlPolicy
import com.example.ortakgaleri.domain.strategy.AccessDeniedException
import java.time.Duration

/** Input for creating a new invite code on an event room (US-Y2). */
data class CreateInviteCodeRequest(
    val eventId: String,
    val actorId: String,
    val role: Role = Role.UPLOADER,
    val ttl: Duration = Duration.ofHours(24),
    val maxUses: Int = 1,
)

/**
 * Admin-only invite-code generation.
 *
 * Produces a unique six-digit code with a short TTL and a bounded number of
 * uses, revokes any previous active code on the same event and stores the
 * plain code on `Event.inviteCode`. Only the admin role may create codes.
 */
class CreateInviteCodeUseCase(
    private val clock: Clock,
    private val eventRepository: EventRepository,
    private val memberRepository: MemberRepository,
    private val inviteCodeRepository: InviteCodeRepository,
    private val generator: InviteCodeGenerator,
    private val accessControl: AccessControlPolicy = AccessControlPolicy(),
    private val maxGenerationAttempts: Int = 10,
) {

    fun execute(request: CreateInviteCodeRequest): InviteCode {
        require(request.ttl > Duration.ZERO) { "ttl must be positive" }
        require(request.maxUses >= 1) { "maxUses must be at least 1" }
        require(request.role != Role.ADMIN) { "An invite code must not grant the ADMIN role" }

        val event = eventRepository.findById(request.eventId)
            ?: throw IllegalArgumentException("Unknown event: ${request.eventId}")
        val role = resolveRole(event, request.actorId)
        accessControl.require(role, AccessAction.MANAGE_MEMBERS)

        val now = clock.now()
        // Allocate before revoking the old code so a generation failure leaves
        // the existing invite untouched.
        val code = generateUniqueCode()
        event.inviteCode?.let { previousCode ->
            inviteCodeRepository.findByCode(previousCode)?.let { previous ->
                if (!previous.isRevoked()) {
                    inviteCodeRepository.save(previous.copy(revokedAt = now))
                }
            }
        }

        val invite = InviteCode(
            code = code,
            eventId = event.id,
            role = request.role,
            createdAt = now,
            expiresAt = now.plus(request.ttl),
            maxUses = request.maxUses,
        )
        inviteCodeRepository.save(invite)
        eventRepository.save(event.copy(inviteCode = code))
        return invite
    }

    private fun generateUniqueCode(): String {
        repeat(maxGenerationAttempts) {
            val candidate = generator.generate()
            if (!InviteCode.isValidFormat(candidate)) {
                throw InviteCodeCreationException("Generator returned a non-6-digit code")
            }
            if (inviteCodeRepository.findByCode(candidate) == null) return candidate
        }
        throw InviteCodeCreationException("Could not allocate a unique invite code")
    }

    private fun resolveRole(event: com.example.ortakgaleri.domain.model.Event, actorId: String): Role {
        val memberRole = memberRepository.findById(event.id, actorId)?.role
        return when {
            memberRole != null -> memberRole
            actorId == event.ownerId -> Role.ADMIN
            else -> throw AccessDeniedException(AccessAction.MANAGE_MEMBERS, Role.VIEWER)
        }
    }
}
