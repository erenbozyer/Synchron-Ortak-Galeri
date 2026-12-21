package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.port.Clock
import com.example.ortakgaleri.domain.port.EventNotifier
import com.example.ortakgaleri.domain.repository.EventRepository
import com.example.ortakgaleri.domain.state.EventState
import com.example.ortakgaleri.domain.state.Expired

/**
 * Orchestrates the side effects around pure [EventState] transitions:
 * persistence, notification on transition, and cleanup of expired event media.
 *
 * The state objects themselves have no side effects.
 */
class EventLifecycleService(
    private val clock: Clock,
    private val eventRepository: EventRepository,
    private val notifier: EventNotifier,
    private val sweeper: ExpireSweeper,
) {

    /** Pure projection of the state at the current clock instant. No side effects. */
    fun currentState(event: Event): EventState =
        event.state.advance(clock.now(), event.schedule)

    /**
     * Advances [event] at the current clock instant. When the state changes it is
     * persisted and the notifier is called. When the resulting state is [Expired],
     * expired media is cleaned up via [ExpireSweeper] (which uses only [StoragePolicy]).
     */
    fun sync(event: Event): Event {
        val now = clock.now()
        val previous = event.state
        val next = previous.advance(now, event.schedule)
        val updated = if (next != previous) {
            val changed = event.copy(state = next)
            eventRepository.save(changed)
            notifier.onStateChanged(changed, previous, next)
            changed
        } else {
            event
        }
        if (updated.state is Expired) {
            sweeper.sweep(updated.toSpace())
        }
        return updated
    }
}
