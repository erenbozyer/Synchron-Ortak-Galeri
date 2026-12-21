package com.example.ortakgaleri.domain.repository

import com.example.ortakgaleri.domain.model.GuestSession

/** Persistence port for device-bound anonymous guest sessions (§10, R7). */
interface GuestSessionRepository {
    /** Upsert by [GuestSession.sessionId]. */
    fun save(session: GuestSession)

    fun findById(sessionId: String): GuestSession?

    fun findByEvent(eventId: String): List<GuestSession>

    fun delete(sessionId: String)
}
