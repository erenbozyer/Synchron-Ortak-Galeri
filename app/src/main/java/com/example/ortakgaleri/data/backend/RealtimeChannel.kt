package com.example.ortakgaleri.data.backend

import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** One realtime notification, e.g. "media uploaded to space X". */
data class RealtimeEvent(
    val topic: String,
    val payload: String,
    val publishedAt: Instant,
)

/**
 * Realtime fan-out port of the backend family (topics are space ids).
 *
 * Subscriptions are cold flows: cancelling the collector unsubscribes and releases
 * the subscriber's inbox (no leaks). Audiences are delivered per topic only.
 */
interface RealtimeChannel {

    suspend fun publish(topic: String, payload: String)

    fun subscribe(topic: String): Flow<RealtimeEvent>
}
