package com.example.ortakgaleri.data.backend.localdisk

import com.example.ortakgaleri.data.backend.RealtimeChannel
import com.example.ortakgaleri.data.backend.RealtimeEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant

/**
 * Realtime fan-out that also journals every published event per topic, so a subscriber
 * that joins later (second app session, process restart) first replays the topic history
 * and then receives live events. Registration and history read happen under one lock,
 * so no event is missed or delivered twice.
 *
 * The journal is a tiny append-only text file; publish runs on [Dispatchers.IO] and
 * registration/history read are synchronous under one monitor so that a subscriber is
 * registered as soon as collection starts (no race between subscription setup and the first
 * publish). Main-thread collectors should use the `subscribeOnIo` helper in `data.backend`.
 */
internal class LocalDiskRealtimeChannel(
    private val rootDir: File,
    private val now: () -> Instant,
) : RealtimeChannel {

    private val lock = Any()
    private val subscribers = mutableMapOf<String, MutableList<Channel<RealtimeEvent>>>()

    override suspend fun publish(topic: String, payload: String) {
        val event = RealtimeEvent(topic = topic, payload = payload, publishedAt = now())
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val journal = journalFile(topic)
                journal.parentFile?.mkdirs()
                journal.appendText(encodeEvent(event), Charsets.UTF_8)
                subscribers[topic]?.forEach { inbox -> inbox.trySend(event) }
            }
        }
    }

    override fun subscribe(topic: String): Flow<RealtimeEvent> = channelFlow {
        val inbox = Channel<RealtimeEvent>(Channel.UNLIMITED)
        val history = synchronized(lock) {
            subscribers.getOrPut(topic) { mutableListOf() }.add(inbox)
            readEvents(topic)
        }
        history.forEach { event -> inbox.trySend(event) }
        try {
            for (event in inbox) {
                send(event)
            }
        } finally {
            synchronized(lock) { subscribers[topic]?.remove(inbox) }
            inbox.close()
        }
    }

    private fun journalFile(topic: String): File = File(rootDir, "${DiskCodec.encode(topic)}.log")

    private fun encodeEvent(event: RealtimeEvent): String =
        "${event.publishedAt.toEpochMilli()}\t${DiskCodec.encode(event.payload)}\n"

    private fun readEvents(topic: String): List<RealtimeEvent> {
        val file = journalFile(topic)
        if (!file.isFile) return emptyList()
        return file.readLines(Charsets.UTF_8).mapNotNull { line ->
            val parts = line.split('\t', limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val publishedAt = parts[0].toLongOrNull() ?: return@mapNotNull null
            val payload = runCatching { DiskCodec.decode(parts[1]) }.getOrNull() ?: return@mapNotNull null
            RealtimeEvent(topic = topic, payload = payload, publishedAt = Instant.ofEpochMilli(publishedAt))
        }
    }
}
