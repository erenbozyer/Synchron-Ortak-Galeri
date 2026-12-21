package com.example.ortakgaleri.domain.model

import java.time.Instant

/**
 * One short-lived, usage-limited invite code for an event room (US-Y2, §10).
 *
 * The plain code is only six digits; security comes from the surrounding rules:
 * a short TTL, a bounded number of successful uses, per-code failed-attempt
 * locking and admin revocation. The code value must never be written to logs,
 * crash reports or analytics.
 *
 * The record is immutable; the use cases persist updated copies.
 */
data class InviteCode(
    val code: String,
    val eventId: String,
    val role: Role,
    val createdAt: Instant,
    val expiresAt: Instant,
    val maxUses: Int = 1,
    val usedCount: Int = 0,
    val failedAttempts: Int = 0,
    val revokedAt: Instant? = null,
    val lockedUntil: Instant? = null,
) {

    init {
        require(isValidFormat(code)) { "Invite code must be exactly $LENGTH digits" }
        require(role != Role.ADMIN) { "An invite code must not grant the ADMIN role" }
        require(maxUses >= 1) { "maxUses must be at least 1" }
        require(usedCount in 0..maxUses) { "usedCount must be between 0 and maxUses" }
        require(failedAttempts >= 0) { "failedAttempts must not be negative" }
        require(expiresAt.isAfter(createdAt)) { "Invite code must expire after it was created" }
    }

    /** True at and after [expiresAt]. */
    fun isExpired(now: Instant): Boolean = !now.isBefore(expiresAt)

    fun isRevoked(): Boolean = revokedAt != null

    /** True while a failed-attempt lock is still in effect. */
    fun isLocked(now: Instant): Boolean = lockedUntil?.let { now.isBefore(it) } ?: false

    fun hasRemainingUses(): Boolean = usedCount < maxUses

    fun remainingUses(): Int = (maxUses - usedCount).coerceAtLeast(0)

    /**
     * Single predicate used by validation: not expired, not revoked, has a use
     * left and is not temporarily locked after too many failed attempts.
     */
    fun isUsable(now: Instant): Boolean =
        !isExpired(now) && !isRevoked() && hasRemainingUses() && !isLocked(now)

    companion object {
        const val LENGTH: Int = 6

        private val PATTERN = Regex("\\d{$LENGTH}")

        /** Exactly six ASCII digits, nothing else. */
        fun isValidFormat(code: String): Boolean = PATTERN.matches(code)
    }
}
