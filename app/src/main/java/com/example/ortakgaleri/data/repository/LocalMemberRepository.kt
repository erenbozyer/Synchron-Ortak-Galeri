package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.domain.model.Member
import com.example.ortakgaleri.domain.model.Role
import com.example.ortakgaleri.domain.repository.MemberRepository
import java.io.File

/** File-backed [MemberRepository] adapter (`repository/members.tsv`). */
class LocalMemberRepository(
    private val rootDir: File,
) : MemberRepository {

    private data class Key(val spaceId: String, val memberId: String)

    private val lock = Any()
    private val file: File get() = File(rootDir, FILE_NAME)
    private val entries = LinkedHashMap<Key, Member>()

    init {
        load()
    }

    override fun add(spaceId: String, member: Member) = synchronized(lock) {
        entries[Key(spaceId, member.id)] = member
        persist()
    }

    override fun findBySpace(spaceId: String): List<Member> = synchronized(lock) {
        entries.filterKeys { it.spaceId == spaceId }.values.toList()
    }

    override fun findById(spaceId: String, memberId: String): Member? = synchronized(lock) {
        entries[Key(spaceId, memberId)]
    }

    override fun updateRole(spaceId: String, memberId: String, role: Role) = synchronized(lock) {
        val key = Key(spaceId, memberId)
        val existing = entries[key] ?: return@synchronized
        entries[key] = existing.copy(role = role)
        persist()
    }

    override fun remove(spaceId: String, memberId: String) = synchronized(lock) {
        if (entries.remove(Key(spaceId, memberId)) != null) persist()
    }

    private fun load() = synchronized(lock) {
        entries.clear()
        for (line in readRepositoryLines(file)) {
            val fields = RepositoryCodec.decodeFields(line, 5) ?: continue
            val parsed = runCatching {
                val spaceId = RepositoryCodec.decode(fields[0])
                val member = Member(
                    id = RepositoryCodec.decode(fields[1]),
                    displayName = RepositoryCodec.decode(fields[2]),
                    role = Role.valueOf(RepositoryCodec.decode(fields[3])),
                    isGuest = RepositoryCodec.decode(fields[4]).toBooleanStrict(),
                )
                Key(spaceId, member.id) to member
            }.getOrNull() ?: continue
            entries[parsed.first] = parsed.second
        }
    }

    private fun persist() = synchronized(lock) {
        val text = entries.entries.joinToString(separator = "\n") { (key, member) ->
            RepositoryCodec.encodeFields(
                RepositoryCodec.encode(key.spaceId),
                RepositoryCodec.encode(member.id),
                RepositoryCodec.encode(member.displayName),
                RepositoryCodec.encode(member.role.name),
                RepositoryCodec.encode(member.isGuest.toString()),
            )
        }
        writeRepositoryFileAtomically(file, text.toByteArray(Charsets.UTF_8))
    }

    private companion object {
        const val FILE_NAME = "members.tsv"
    }
}
