package com.example.ortakgaleri.domain.command

/**
 * Flexible-phase Command pattern.
 * [execute] performs the work; [cancel] stops running work and cleans partial files.
 * Retry is never implemented here (only WorkManager backoff retries).
 */
interface Command {
    val id: String
    fun execute()
    fun cancel()
}
