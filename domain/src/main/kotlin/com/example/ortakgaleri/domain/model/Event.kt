package com.example.ortakgaleri.domain.model

import com.example.ortakgaleri.domain.state.EventState
import com.example.ortakgaleri.domain.state.Scheduled

/**
 * Persisted event room entity. [state] is always derived from [schedule] via the
 * pure [EventState] machinery; side effects live in
 * [com.example.ortakgaleri.domain.usecase.EventLifecycleService].
 */
data class Event(
    val id: String,
    val name: String,
    val schedule: EventSchedule,
    val state: EventState = Scheduled,
    val ownerId: String? = null,
    val inviteCode: String? = null,
    val storageMode: StorageMode = StorageMode.TEMPORARY,
) {
    fun toSpace(): EventSpace = EventSpace(
        id = id,
        name = name,
        schedule = schedule,
        storageMode = storageMode,
    )
}
