package com.example.ortakgaleri.domain.command

/**
 * Persistence port for command records. Room implements this in `:app/data/local`.
 */
interface CommandStore {
    fun save(record: CommandRecord)
    fun pending(): List<CommandRecord>
    fun remove(commandId: String)
}
