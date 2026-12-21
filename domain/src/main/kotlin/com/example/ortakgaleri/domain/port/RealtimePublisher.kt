package com.example.ortakgaleri.domain.port

import com.example.ortakgaleri.domain.observer.FolderEvent

/**
 * Outbound realtime port: publishes folder/space changes to other participants.
 *
 * The local in-process fan-out is [com.example.ortakgaleri.domain.observer.FolderChannel];
 * this port is for the remote transport (Supabase Realtime, WebSocket, push, ...).
 * The Android implementation belongs to `:app/data` or `:app/platform`.
 *
 * The event already carries its folder id; [spaceId] is passed explicitly so a
 * transport can route without inspecting the event type.
 */
fun interface RealtimePublisher {
    fun publish(spaceId: String, event: FolderEvent)
}
