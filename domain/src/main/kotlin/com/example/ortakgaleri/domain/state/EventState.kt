package com.example.ortakgaleri.domain.state

import com.example.ortakgaleri.domain.model.EventSchedule
import java.time.Instant

/**
 * Pure State pattern for an event room.
 *
 * State objects only answer "what can I do now?" and "what state is next?".
 * They never persist, notify or delete anything: those side effects belong to
 * [com.example.ortakgaleri.domain.usecase.EventLifecycleService].
 *
 * Boundary semantics (all inclusive on the new state):
 *  - `now < start`            -> [Scheduled]
 *  - `start <= now < end`     -> [Active]
 *  - `now >= end`             -> [Ended], unless expired (when `expiresAt != null`)
 *  - `now >= expiresAt`       -> [Expired] (never happens when `expiresAt == null`)
 */
sealed class EventState {

    abstract fun canUpload(): Boolean

    abstract fun canDownload(): Boolean

    /** True for [Ended] and [Expired]: the room's running lifetime is over. */
    fun isFinished(): Boolean = this is Ended || this is Expired

    /**
     * Pure transition based on [now] and [schedule]. Returns [this] when no
     * transition applies. Transitions never move backwards under a normal clock,
     * except that a fresh state can be resolved from any earlier state.
     */
    abstract fun advance(now: Instant, schedule: EventSchedule): EventState

    companion object {
        /** State before anything has been evaluated: [Scheduled]. */
        fun initial(): EventState = Scheduled

        /** Canonical state for [now] and [schedule], independent of the current state. */
        fun resolve(now: Instant, schedule: EventSchedule): EventState = Scheduled.advance(now, schedule)
    }
}

/** Before `start`: room exists but nobody may upload or download yet. */
object Scheduled : EventState() {
    override fun canUpload(): Boolean = false

    override fun canDownload(): Boolean = false

    override fun advance(now: Instant, schedule: EventSchedule): EventState = when {
        schedule.isExpired(now) -> Expired
        !now.isBefore(schedule.end) -> Ended
        !now.isBefore(schedule.start) -> Active
        else -> this
    }

    override fun toString(): String = "Scheduled"
}

/** Between `start` (inclusive) and `end` (exclusive): full participation. */
object Active : EventState() {
    override fun canUpload(): Boolean = true

    override fun canDownload(): Boolean = true

    override fun advance(now: Instant, schedule: EventSchedule): EventState = when {
        schedule.isExpired(now) -> Expired
        !now.isBefore(schedule.end) -> Ended
        now.isBefore(schedule.start) -> Scheduled
        else -> this
    }

    override fun toString(): String = "Active"
}

/** At/after `end` (inclusive): uploads closed, existing media still downloadable. */
object Ended : EventState() {
    override fun canUpload(): Boolean = false

    override fun canDownload(): Boolean = true

    override fun advance(now: Instant, schedule: EventSchedule): EventState =
        if (schedule.isExpired(now)) Expired else this

    override fun toString(): String = "Ended"
}

/** At/after `expiresAt` (inclusive): room closed, read-only derived state (K-1). */
object Expired : EventState() {
    override fun canUpload(): Boolean = false

    override fun canDownload(): Boolean = false

    override fun advance(now: Instant, schedule: EventSchedule): EventState = this

    override fun toString(): String = "Expired"
}
