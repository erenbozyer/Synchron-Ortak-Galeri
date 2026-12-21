package com.example.ortakgaleri.domain.repository

import com.example.ortakgaleri.domain.model.Event

/** Persistence port for event rooms and their reconciled lifecycle state. */
interface EventRepository {
    fun save(event: Event)
    fun findById(eventId: String): Event?
    fun findAll(): List<Event>
}
