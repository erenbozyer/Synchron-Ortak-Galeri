package com.example.ortakgaleri.domain.observer

import java.util.concurrent.CopyOnWriteArrayList

/**
 * Concrete [Subject] for [FolderEvent]s (Observer pattern).
 *
 * Thread-safe: iteration in [notifyObservers] works on a snapshot, so subscribing
 * or unsubscribing inside a callback is safe. Observers removed before a
 * notification does not receive it.
 */
class FolderChannel : Subject<FolderEvent> {

    private val observers = CopyOnWriteArrayList<Observer<FolderEvent>>()

    override fun subscribe(observer: Observer<FolderEvent>): Subscription {
        observers.add(observer)
        var active = true
        return Subscription {
            if (active) {
                active = false
                observers.remove(observer)
            }
        }
    }

    override fun notifyObservers(event: FolderEvent) {
        for (observer in observers) {
            observer.onEvent(event)
        }
    }

    /** Current number of active subscribers (useful for diagnostics/tests). */
    fun subscriberCount(): Int = observers.size
}
