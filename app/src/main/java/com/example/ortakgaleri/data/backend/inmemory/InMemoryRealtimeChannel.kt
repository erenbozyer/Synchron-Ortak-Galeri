package com.example.ortakgaleri.data.backend.inmemory

import com.example.ortakgaleri.data.backend.RealtimeChannel
import com.example.ortakgaleri.data.backend.RealtimeEvent
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant

internal class InMemoryRealtimeChannel(
    private val now: () -> Instant,
) : RealtimeChannel {

    private val mutex = Mutex()
    private val subscribers = mutableMapOf<String, MutableList<Channel<RealtimeEvent>>>()

    override suspend fun publish(topic: String, payload: String) {
        val event = RealtimeEvent(topic = topic, payload = payload, publishedAt = now())
        mutex.withLock {
            subscribers[topic]?.forEach { inbox -> inbox.trySend(event) }
        }
    }

    override fun subscribe(topic: String): Flow<RealtimeEvent> = channelFlow {
        val inbox = Channel<RealtimeEvent>(Channel.UNLIMITED)
        mutex.withLock {
            subscribers.getOrPut(topic) { mutableListOf() }.add(inbox)
        }
        try {
            for (event in inbox) {
                send(event)
            }
        } finally {
            withContext(NonCancellable) {
                mutex.withLock { subscribers[topic]?.remove(inbox) }
            }
            inbox.close()
        }
    }
}
