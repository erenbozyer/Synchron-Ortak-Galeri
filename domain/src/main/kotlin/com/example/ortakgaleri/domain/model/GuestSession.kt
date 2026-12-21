package com.example.ortakgaleri.domain.model

import java.time.Instant

/**
 * Device-bound anonymous guest identity for exactly one event room (§10, R7).
 *
 * A guest session is valid only while its event is still running (not `Ended`
 * or `Expired`), before its own optional TTL and until it is revoked. The
 * Android `AuthService` owns the actual session token; this is the domain record
 * used to invalidate it when the event ends.
 */
data class GuestSession(
    val sessionId: String,
    val eventId: String,
    val memberId: String,
    val issuedAt: Instant,
    val expiresAt: Instant? = null,
    val revokedAt: Instant? = null,
) {

    /** `null` [expiresAt] means the event lifecycle alone bounds the session. */
    fun isExpired(now: Instant): Boolean = expiresAt != null && !now.isBefore(expiresAt)

    fun isRevoked(): Boolean = revokedAt != null

    fun isActive(now: Instant): Boolean = !isExpired(now) && !isRevoked()
}
