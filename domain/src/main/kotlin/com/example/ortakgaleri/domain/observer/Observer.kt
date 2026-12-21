package com.example.ortakgaleri.domain.observer

import com.example.ortakgaleri.domain.model.MediaItem

/**
 * GoF Observer. The `:app` layer adapts [Subject] to a `Flow` with `callbackFlow`
 * and `awaitClose` so subscriptions never leak.
 */
fun interface Observer<T> {
    fun onEvent(event: T)
}

/** Handle returned by [Subject.subscribe]; calling [unsubscribe] is idempotent. */
fun interface Subscription {
    fun unsubscribe()
}

/** GoF Subject: maintains observers and notifies them of domain events. */
interface Subject<T> {
    fun subscribe(observer: Observer<T>): Subscription

    fun notifyObservers(event: T)
}

/** Domain events published by a folder/space channel. */
sealed interface FolderEvent {
    val folderId: String

    data class MediaAdded(
        override val folderId: String,
        val media: MediaItem,
    ) : FolderEvent

    data class MediaRemoved(
        override val folderId: String,
        val mediaId: String,
    ) : FolderEvent

    data class ReactionAdded(
        override val folderId: String,
        val mediaId: String,
        val reaction: String,
        val memberId: String? = null,
    ) : FolderEvent
}
