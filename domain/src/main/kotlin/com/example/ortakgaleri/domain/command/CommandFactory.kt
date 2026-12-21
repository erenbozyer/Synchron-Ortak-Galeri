package com.example.ortakgaleri.domain.command

/** Reconstructs a runnable [Command] from its persisted [CommandRecord]. */
fun interface CommandFactory {
    fun create(record: CommandRecord): Command
}
