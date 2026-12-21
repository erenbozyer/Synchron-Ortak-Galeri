package com.example.ortakgaleri.domain.port

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.state.EventState

/**
 * Side-effect port for user-visible event notifications. Implemented in `:app/platform`
 * (Android notification / in-app notification).
 */
fun interface EventNotifier {
    fun onStateChanged(event: Event, previous: EventState, current: EventState)
}
