package com.example.ortakgaleri.domain.command

import com.example.ortakgaleri.domain.port.CommandScheduler

/**
 * Skeletal command queue (flexible phase, F7/F6-lite).
 * Persists the record before scheduling so a process death cannot lose it.
 */
class CommandQueue(
    private val store: CommandStore,
    private val scheduler: CommandScheduler,
) {
    fun enqueue(record: CommandRecord) {
        store.save(record)
        scheduler.schedule(record.id)
    }

    fun cancel(commandId: String) {
        scheduler.cancel(commandId)
        store.remove(commandId)
    }

    fun pending(): List<CommandRecord> = store.pending()
}
