package com.example.ortakgaleri.data.repository

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.model.EventSchedule
import com.example.ortakgaleri.domain.model.StorageMode
import com.example.ortakgaleri.domain.repository.EventRepository
import com.example.ortakgaleri.domain.state.Active
import com.example.ortakgaleri.domain.state.Ended
import com.example.ortakgaleri.domain.state.EventState
import com.example.ortakgaleri.domain.state.Expired
import com.example.ortakgaleri.domain.state.Scheduled
import java.io.File
import java.time.Instant

/** File-backed [EventRepository] adapter (`repository/events.tsv`). */
class LocalEventRepository(
    private val rootDir: File,
) : EventRepository {

    private val lock = Any()
    private val file: File get() = File(rootDir, FILE_NAME)
    private val events = LinkedHashMap<String, Event>()

    init {
        load()
    }

    override fun save(event: Event) = synchronized(lock) {
        events[event.id] = event
        persist()
    }

    override fun findById(eventId: String): Event? = synchronized(lock) { events[eventId] }

    override fun findAll(): List<Event> = synchronized(lock) { events.values.toList() }

    private fun load() = synchronized(lock) {
        events.clear()
        for (line in readRepositoryLines(file)) {
            val fields = RepositoryCodec.decodeFields(line, 10) ?: continue
            val parsed = runCatching {
                val id = RepositoryCodec.decode(fields[0])
                val name = RepositoryCodec.decode(fields[1])
                val start = Instant.ofEpochMilli(RepositoryCodec.decodeLong(fields[2]))
                val end = Instant.ofEpochMilli(RepositoryCodec.decodeLong(fields[3]))
                val expiresAt = RepositoryCodec.decodeNullable(fields[4])
                    ?.let { Instant.ofEpochMilli(it.toLong()) }
                val state = stateFromName(RepositoryCodec.decode(fields[5]))
                val ownerId = RepositoryCodec.decodeNullable(fields[6])
                val inviteCode = RepositoryCodec.decodeNullable(fields[7])
                val storageMode = StorageMode.valueOf(RepositoryCodec.decode(fields[8]))
                val event = Event(
                    id = id,
                    name = name,
                    schedule = EventSchedule(start = start, end = end, expiresAt = expiresAt),
                    state = state,
                    ownerId = ownerId,
                    inviteCode = inviteCode,
                    storageMode = storageMode,
                )
                event
            }.getOrNull() ?: continue
            events[parsed.id] = parsed
        }
    }

    private fun persist() = synchronized(lock) {
        val text = events.values.joinToString(separator = "\n") { event ->
            RepositoryCodec.encodeFields(
                RepositoryCodec.encode(event.id),
                RepositoryCodec.encode(event.name),
                RepositoryCodec.encodeLong(event.schedule.start.toEpochMilli()),
                RepositoryCodec.encodeLong(event.schedule.end.toEpochMilli()),
                RepositoryCodec.encodeNullable(event.schedule.expiresAt?.toEpochMilli()?.toString()),
                RepositoryCodec.encode(event.state.toString()),
                RepositoryCodec.encodeNullable(event.ownerId),
                RepositoryCodec.encodeNullable(event.inviteCode),
                RepositoryCodec.encode(event.storageMode.name),
                // Reserved field so future additive fields do not break older readers.
                RepositoryCodec.encode("1"),
            )
        }
        writeRepositoryFileAtomically(file, text.toByteArray(Charsets.UTF_8))
    }

    private fun stateFromName(name: String): EventState = when (name) {
        "Scheduled" -> Scheduled
        "Active" -> Active
        "Ended" -> Ended
        "Expired" -> Expired
        else -> error("Unknown event state: $name")
    }

    private companion object {
        const val FILE_NAME = "events.tsv"
    }
}
