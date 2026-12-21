package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.domain.model.InviteCode
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.repository.InviteCodeRepository
import java.io.File
import java.time.Instant

/** File-backed [InviteCodeRepository] adapter (`repository/invite-codes.tsv`). */
class LocalInviteCodeRepository(
    private val rootDir: File,
) : InviteCodeRepository {

    private val lock = Any()
    private val file: File get() = File(rootDir, FILE_NAME)
    private val codes = LinkedHashMap<String, InviteCode>()

    init {
        load()
    }

    override fun save(invite: InviteCode) = synchronized(lock) {
        codes[invite.code] = invite
        persist()
    }

    override fun findByCode(code: String): InviteCode? = synchronized(lock) { codes[code] }

    override fun findByEvent(eventId: String): List<InviteCode> = synchronized(lock) {
        codes.values.filter { it.eventId == eventId }
    }

    override fun delete(code: String) = synchronized(lock) {
        if (codes.remove(code) != null) persist()
    }

    private fun load() = synchronized(lock) {
        codes.clear()
        for (line in readRepositoryLines(file)) {
            val fields = RepositoryCodec.decodeFields(line, 12) ?: continue
            val parsed = runCatching {
                val invite = InviteCode(
                    code = RepositoryCodec.decode(fields[0]),
                    eventId = RepositoryCodec.decode(fields[1]),
                    role = Role.valueOf(RepositoryCodec.decode(fields[2])),
                    createdAt = Instant.ofEpochMilli(RepositoryCodec.decodeLong(fields[3])),
                    expiresAt = Instant.ofEpochMilli(RepositoryCodec.decodeLong(fields[4])),
                    maxUses = RepositoryCodec.decodeInt(fields[5]),
                    usedCount = RepositoryCodec.decodeInt(fields[6]),
                    failedAttempts = RepositoryCodec.decodeInt(fields[7]),
                    revokedAt = RepositoryCodec.decodeNullable(fields[8])
                        ?.let { Instant.ofEpochMilli(it.toLong()) },
                    lockedUntil = RepositoryCodec.decodeNullable(fields[9])
                        ?.let { Instant.ofEpochMilli(it.toLong()) },
                )
                invite
            }.getOrNull() ?: continue
            codes[parsed.code] = parsed
        }
    }

    private fun persist() = synchronized(lock) {
        val text = codes.values.joinToString(separator = "\n") { invite ->
            RepositoryCodec.encodeFields(
                RepositoryCodec.encode(invite.code),
                RepositoryCodec.encode(invite.eventId),
                RepositoryCodec.encode(invite.role.name),
                RepositoryCodec.encodeLong(invite.createdAt.toEpochMilli()),
                RepositoryCodec.encodeLong(invite.expiresAt.toEpochMilli()),
                RepositoryCodec.encodeInt(invite.maxUses),
                RepositoryCodec.encodeInt(invite.usedCount),
                RepositoryCodec.encodeInt(invite.failedAttempts),
                RepositoryCodec.encodeNullable(invite.revokedAt?.toEpochMilli()?.toString()),
                RepositoryCodec.encodeNullable(invite.lockedUntil?.toEpochMilli()?.toString()),
                RepositoryCodec.encode("1"),
                RepositoryCodec.encode("1"),
            )
        }
        writeRepositoryFileAtomically(file, text.toByteArray(Charsets.UTF_8))
    }

    private companion object {
        const val FILE_NAME = "invite-codes.tsv"
    }
}
