package com.example.ortakgaleri.domain.port

/**
 * Execution/scheduling port for persisted commands. Implemented by
 * `WorkManagerScheduler` in `:app/platform`; WorkManager is only the engine.
 */
interface CommandScheduler {
    fun schedule(commandId: String)
    fun cancel(commandId: String)
}
