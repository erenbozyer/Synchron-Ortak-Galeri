package com.example.ortakgaleri.domain.repository

import com.example.ortakgaleri.domain.model.InviteCode

/**
 * Persistence port for invite-code records (TTL, remaining uses, failed
 * attempts, revocation). Codes are globally unique so lookup is by code.
 */
interface InviteCodeRepository {
    /** Upsert by [InviteCode.code]. */
    fun save(invite: InviteCode)

    fun findByCode(code: String): InviteCode?

    fun findByEvent(eventId: String): List<InviteCode>

    fun delete(code: String)
}
