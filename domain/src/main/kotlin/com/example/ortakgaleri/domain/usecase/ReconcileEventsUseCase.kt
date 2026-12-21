package com.example.ortakgaleri.domain.usecase

import com.example.ortakgaleri.domain.model.Event
import com.example.ortakgaleri.domain.repository.EventRepository

/**
 * Reconciles event states on app start and on return to foreground.
 *
 * If the device was off while an event started, ended or expired, the first
 * reconcile computes the correct Ended/Expired state using [com.example.ortakgaleri.domain.port.Clock].
 * WorkManager is only a best-effort helper; this use case is the source of truth.
 */
class ReconcileEventsUseCase(
    private val eventRepository: EventRepository,
    private val lifecycleService: EventLifecycleService,
) {

    fun reconcile(): List<Event> =
        eventRepository.findAll().map { lifecycleService.sync(it) }

    fun reconcile(eventId: String): Event? =
        eventRepository.findById(eventId)?.let { lifecycleService.sync(it) }
}
