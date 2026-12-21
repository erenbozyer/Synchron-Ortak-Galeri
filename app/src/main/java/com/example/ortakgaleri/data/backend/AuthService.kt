package com.example.ortakgaleri.data.backend

import java.time.Duration
import java.time.Instant

/** A signed-in identity. Guests are device-scoped anonymous identities (§10). */
data class BackendSession(
    val userId: String,
    val displayName: String,
    val anonymous: Boolean,
    val issuedAt: Instant,
    val expiresAt: Instant,
) {
    fun isExpired(now: Instant): Boolean = !expiresAt.isAfter(now)
}

/** Authentication port of the backend family. */
interface AuthService {

    /** Starts an anonymous guest session. */
    suspend fun signInAsGuest(
        displayName: String,
        sessionTtl: Duration = Duration.ofHours(24),
    ): BackendSession

    /** The active session, or null when signed out or expired (an expired session is discarded). */
    suspend fun currentSession(): BackendSession?

    suspend fun signOut()
}
