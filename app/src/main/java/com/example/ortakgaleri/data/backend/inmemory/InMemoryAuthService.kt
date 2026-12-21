package com.example.ortakgaleri.data.backend.inmemory

import com.example.ortakgaleri.data.backend.AuthService
import com.example.ortakgaleri.data.backend.BackendSession
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.util.UUID

internal class InMemoryAuthService(
    private val now: () -> Instant,
) : AuthService {

    private val mutex = Mutex()
    private var session: BackendSession? = null

    override suspend fun signInAsGuest(displayName: String, sessionTtl: Duration): BackendSession =
        mutex.withLock {
            val issuedAt = now()
            BackendSession(
                userId = "guest-${UUID.randomUUID()}",
                displayName = displayName,
                anonymous = true,
                issuedAt = issuedAt,
                expiresAt = issuedAt.plus(sessionTtl),
            ).also { session = it }
        }

    override suspend fun currentSession(): BackendSession? = mutex.withLock {
        val current = session ?: return@withLock null
        if (current.isExpired(now())) {
            session = null
            null
        } else {
            current
        }
    }

    override suspend fun signOut() {
        mutex.withLock { session = null }
    }
}
