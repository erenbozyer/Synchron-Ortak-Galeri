package com.example.ortakgaleri.platform

import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.ortakgaleri.domain.port.CommandScheduler
import java.util.concurrent.TimeUnit

/**
 * [CommandScheduler] portunun WorkManager adaptörü.
 *
 * Sınır (yol haritası §5): WorkManager **motordur, mantık değil**. Bu sınıf yalnızca
 * `commandId` için tek seferlik (`OneTimeWorkRequest`) bir iş planlar/iptal eder. İşin içeriği
 * domain `Command`'udur ve [CommandExecutor] üzerinden çalışır.
 *
 * Retry yalnızca WorkManager tarafındadır:
 * - `CommandWorker` hata durumunda `Result.retry()` döner,
 * - `runAttemptCount + 1 >= maxAttempts` olunca `Result.failure()`.
 * - Üstel backoff (`BackoffPolicy.EXPONENTIAL`); WorkManager en az 10 sn taban uygular.
 * Decorator yükleme hattında `RetryUploader` yoktur.
 *
 * @param initialDelayMillisFor komut kaydındaki `scheduledAt`'a göre ilk gecikme (ms);
 *   varsayılan 0 (hemen). DI katmanı `CommandStore`'dan okuyan bir sağlayıcı bağlayabilir.
 * @param backoffMillis üstel backoff başlangıcı; en az [MIN_BACKOFF_MILLIS] (10 sn).
 */
class WorkManagerScheduler(
    private val workManager: WorkManager,
    executor: CommandExecutor,
    private val maxAttempts: Int = CommandWorker.DEFAULT_MAX_ATTEMPTS,
    private val backoffMillis: Long = DEFAULT_BACKOFF_MILLIS,
    private val initialDelayMillisFor: (commandId: String) -> Long = { 0L },
) : CommandScheduler {

    init {
        CommandWorkerBridge.executor = executor
    }

    override fun schedule(commandId: String) {
        val input = workDataOf(
            CommandWorker.KEY_COMMAND_ID to commandId,
            CommandWorker.KEY_MAX_ATTEMPTS to maxAttempts.coerceAtLeast(1),
        )
        val builder: OneTimeWorkRequest.Builder = OneTimeWorkRequestBuilder<CommandWorker>()
            .setInputData(input)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                backoffMillis.coerceAtLeast(MIN_BACKOFF_MILLIS),
                TimeUnit.MILLISECONDS,
            )
            .addTag(TAG)

        val delayMs = initialDelayMillisFor(commandId)
        if (delayMs > 0) {
            builder.setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
        }

        // Aynı commandId için ikinci çağrı (ör. süreç yeniden başladı) yeni iş çoğaltmaz.
        workManager.enqueueUniqueWork(uniqueWorkName(commandId), ExistingWorkPolicy.KEEP, builder.build())
    }

    override fun cancel(commandId: String) {
        workManager.cancelUniqueWork(uniqueWorkName(commandId))
    }

    companion object {
        const val TAG = "ortakgaleri-command"
        const val MIN_BACKOFF_MILLIS = 10_000L
        const val DEFAULT_BACKOFF_MILLIS = 10_000L

        fun uniqueWorkName(commandId: String): String = "ortakgaleri-command-$commandId"
    }
}
