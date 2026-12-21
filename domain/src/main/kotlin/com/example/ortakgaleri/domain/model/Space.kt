package com.example.ortakgaleri.domain.model

/**
 * A storage space: either a persistent common folder or a time-bounded event room.
 * Storage policy decisions are keyed off the concrete type of [Space].
 */
sealed interface Space {
    val id: String
    val name: String

    /** Storage mode chosen at creation; defaults to temporary for legacy records. */
    val storageMode: StorageMode
        get() = StorageMode.TEMPORARY
}

data class FolderSpace(
    override val id: String,
    override val name: String,
    val parentId: String? = null,
    override val storageMode: StorageMode = StorageMode.TEMPORARY,
) : Space

data class EventSpace(
    override val id: String,
    override val name: String,
    val schedule: EventSchedule,
    override val storageMode: StorageMode = StorageMode.TEMPORARY,
) : Space
