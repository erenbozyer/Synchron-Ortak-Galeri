package com.example.ortakgaleri.domain.strategy

import com.example.ortakgaleri.domain.model.InviteCode
import java.time.Duration
import java.time.Instant

/**
 * Pure rules for invite-code failed attempts and successful uses (§10).
 *
 * Failed attempts are counted per code. After [MAX_FAILED_ATTEMPTS] consecutive
 * failures the code is locked for [LOCKOUT_DURATION]; a successful join resets
 * the counter. Platform code should additionally rate-limit by device, because
 * a completely unknown code has no record to count against.
 */
object InviteCodePolicy {

    const val MAX_FAILED_ATTEMPTS: Int = 5

    val LOCKOUT_DURATION: Duration = Duration.ofMinutes(15)

    /** Records one rejected validation and locks the code when the limit is reached. */
    fun onFailedAttempt(invite: InviteCode, now: Instant): InviteCode {
        val attempts = invite.failedAttempts + 1
        val lock = if (attempts >= MAX_FAILED_ATTEMPTS) now.plus(LOCKOUT_DURATION) else invite.lockedUntil
        return invite.copy(failedAttempts = attempts, lockedUntil = lock)
    }

    /** Records one successful join: consumes a use and clears failure state. */
    fun onSuccessfulUse(invite: InviteCode): InviteCode {
        require(invite.hasRemainingUses()) { "Invite code has no remaining uses" }
        return invite.copy(
            usedCount = invite.usedCount + 1,
            failedAttempts = 0,
            lockedUntil = null,
        )
    }
}
