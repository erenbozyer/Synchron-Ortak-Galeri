package com.example.ortakgaleri.platform

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.ortakgaleri.domain.command.CommandFactory
import com.example.ortakgaleri.domain.command.CommandStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Komut yürütücüsü köprüsü. WorkManager yalnızca motordur: `CommandWorker` bu arayüzü çağırır;
 * komutun ne yapacağı (domain `Command`), kayıt/kuyruk ve iptal mantığı domain'dedir.
 */
interface CommandExecutor {
    /** Komutu çalıştırır. Hata fırlatırsa WorkManager `Result.retry()` kararı verir. */
    fun execute(commandId: String)

    /** İptal/durdurma sırasında yarım dosya (`.part`) temizliği için çağrılır. */
    fun cancel(commandId: String) {}
}

/**
 * `CommandStore` + `CommandFactory` üzerinden çalışan varsayılan yürütücü.
 * Kayıt yoksa (zaten tamamlanmış/iptal edilmiş) sessizce döner.
 */
class StoreCommandExecutor(
    private val store: CommandStore,
    private val factory: CommandFactory,
) : CommandExecutor {

    override fun execute(commandId: String) {
        val record = store.pending().firstOrNull { it.id == commandId } ?: return
        val command = factory.create(record)
        command.execute()
        store.remove(commandId)
    }

    override fun cancel(commandId: String) {
        val record = store.pending().firstOrNull { it.id == commandId } ?: return
        runCatching { factory.create(record).cancel() }
    }
}

/**
 * WorkManager'ın başlattığı işçi. `CommandWorkerBridge.executor` üzerinden domain komutunu
 * çalıştırır.
 *
 * Retry YALNIZCA burada, WorkManager backoff'u ile yapılır; decorator zincirinde `RetryUploader`
 * yoktur. `runAttemptCount` sıfır tabanlıdır; toplam deneme sayısı `maxAttempts`'a ulaşınca
 * `Result.failure()` döner. İptal `CancellationException` ile yakalanır ve `NonCancellable`
 * bağlamda `executor.cancel(commandId)` çağrılarak `.part` temizliği tetiklenir.
 */
class CommandWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val commandId = inputData.getString(KEY_COMMAND_ID) ?: return Result.failure()
        val maxAttempts = inputData.getInt(KEY_MAX_ATTEMPTS, DEFAULT_MAX_ATTEMPTS).coerceAtLeast(1)
        val executor = CommandWorkerBridge.executor ?: return Result.failure(
            workDataOf(KEY_ERROR to "CommandWorkerBridge.executor atanmamış"),
        )

        return try {
            withContext(Dispatchers.IO) { executor.execute(commandId) }
            Result.success()
        } catch (e: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { executor.cancel(commandId) }
            }
            throw e
        } catch (t: Throwable) {
            val failedAttempts = runAttemptCount + 1
            if (failedAttempts >= maxAttempts) {
                Result.failure(
                    workDataOf(
                        KEY_ERROR to (t.message ?: t.javaClass.simpleName),
                        KEY_ATTEMPTS to failedAttempts,
                    ),
                )
            } else {
                Result.retry()
            }
        }
    }

    companion object {
        const val KEY_COMMAND_ID = "commandId"
        const val KEY_MAX_ATTEMPTS = "maxAttempts"
        const val KEY_ERROR = "error"
        const val KEY_ATTEMPTS = "attempts"
        const val DEFAULT_MAX_ATTEMPTS = 4

        /** Deneme sınırı kararı (saf yardımcı; birim testte doğrulanabilir). */
        fun shouldRetry(failedAttempts: Int, maxAttempts: Int): Boolean =
            failedAttempts < maxAttempts.coerceAtLeast(1)
    }
}

/**
 * `CommandWorker` ile `WorkManagerScheduler` arasındaki köprü. WorkManager işçiyi kendisi
 * (yansıma/WorkerFactory ile) örneklediği için yürütücü tek bir noktadan erişilir.
 * `WorkManagerScheduler` örneği oluşturulurken buraya yazılır; DI katmanı ayrıca
 * `CommandWorkerBridge.executor = ...` atayabilir.
 */
object CommandWorkerBridge {
    @Volatile
    var executor: CommandExecutor? = null
}
