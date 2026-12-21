package com.example.ortakgaleri.domain.command

import java.time.Instant

/**
 * Serializable description of a command, stored in Room so it survives process
 * death and can be reconstructed by [CommandFactory].
 */
data class CommandRecord(
    val id: String,
    val type: String,
    val payload: String,
    val createdAt: Instant = Instant.EPOCH,
    val attempts: Int = 0,
)
