package com.example.ortakgaleri.spike

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import org.junit.Test
import org.junit.runner.RunWith

/**
 * S2 — WorkManager spike (T1b.2 / G1.3 mini kontrol).
 *
 * DİKKAT: Bu dosya bu makinede DERLENMEDİ ve ÇALIŞTIRILMADI (Android SDK/cihaz yok).
 * Cihazda geçici olarak app/src/androidTest/java/... altına kopyalanıp çalıştırılır.
 * Sonuçlar Logcat "S2Spike" etiketiyle izlenir; adımlar docs/spikes/workmanager.md §3'tedir.
 */
@RunWith(AndroidJUnit4::class)
class WorkManagerSpikeTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val wm: WorkManager
        get() = WorkManager.getInstance(context)

    /** Denemeleri loglayıp yapılandırılabilir şekilde retry/failure dönen worker. */
    class SpikeRetryWorker(
        appContext: Context,
        params: WorkerParameters,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result {
            val maxAttempts = inputData.getInt(KEY_MAX_ATTEMPTS, 3)
            val id = inputData.getString(KEY_ID) ?: "?"
            Log.i("S2Spike", "doWork id=$id runAttemptCount=$runAttemptCount max=$maxAttempts")
            return try {
                delay(500)
                if (runAttemptCount + 1 >= maxAttempts) {
                    Log.i("S2Spike", "doWork id=$id -> failure (deneme sınırı)")
                    Result.failure(workDataOf(KEY_ID to id, "attempts" to runAttemptCount + 1))
                } else {
                    Log.i("S2Spike", "doWork id=$id -> retry")
                    Result.retry()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // İptal edilirse .part temizliği burada (NonCancellable) yapılır.
                Log.i("S2Spike", "doWork id=$id cancelled -> .part temizliği")
                throw e
            }
        }
    }

    /**
     * S2-4: Result.retry() + runAttemptCount üst sınırı + backoff.
     * Beklenen: denemeler arası artan gecikme (varsayılan 30 sn exponential) ve maxAttempts
     * sonrası FAILED. Cihazda çalıştırırken logcat'te süreleri not edin.
     */
    @Test
    fun retryWithAttemptCap() {
        val input = workDataOf(KEY_ID to "retry-cap", KEY_MAX_ATTEMPTS to 3)
        val req = OneTimeWorkRequestBuilder<SpikeRetryWorker>()
            .setInputData(input)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()
        wm.enqueueUniqueWork("spike-retry-cap", ExistingWorkPolicy.KEEP, req)
        Log.i("S2Spike", "S2-4 enqueued id=${req.id} (beklenen: ~10s + ~20s backoff, 3. denemede failure)")
    }

    /**
     * S2-1/S2-2: 2 dk gecikmeli iş + iptal. Test bittikten sonra süreç öldürülmeden önce
     * ikinci aşama manuel yapılır: işi enqueue et, `adb shell am kill` ile süreci öldür,
     * 2 dk sonra logcat'te doWork görülmeli.
     */
    @Test
    fun delayedWork_enqueueAndCancel() {
        val req = OneTimeWorkRequestBuilder<SpikeRetryWorker>()
            .setInputData(workDataOf(KEY_ID to "delayed-cancel", KEY_MAX_ATTEMPTS to 5))
            .setInitialDelay(2, TimeUnit.MINUTES)
            .addTag(TAG)
            .build()
        wm.enqueueUniqueWork("spike-delayed", ExistingWorkPolicy.REPLACE, req)
        Log.i("S2Spike", "S2-1 enqueued delayed id=${req.id}; 5 sn sonra iptal edilecek")
        // Instrumentation testinde bekleme yerine ikinci test/cancel çağrısı da kullanılabilir.
        // Aşağıdaki iptal örneği yalnızca çağrı biçimini gösterir:
        // wm.cancelUniqueWork("spike-delayed")
        Log.i("S2Spike", "S2-1 cancel örneği: wm.cancelUniqueWork(\"spike-delayed\")")
    }

    /** S2-1 iptal çağrısını ayrı testte yapar (önceki işi iptal eder). */
    @Test
    fun cancelDelayedWork() {
        wm.cancelUniqueWork("spike-delayed")
        Log.i("S2Spike", "S2-1 cancelled unique work 'spike-delayed'")
    }

    /** S2-6: Periyodik iş 15 dk alt sınırı. 5 dk denemesi IllegalArgumentException vermeli. */
    @Test
    fun periodicMinimumInterval15Minutes() {
        var rejected = false
        try {
            PeriodicWorkRequestBuilder<SpikeRetryWorker>(5, TimeUnit.MINUTES).build()
        } catch (e: IllegalArgumentException) {
            rejected = true
            Log.i("S2Spike", "S2-6 5 dk periyodik reddedildi: ${e.message}")
        }
        Log.i("S2Spike", "S2-6 5dk rejected=$rejected")
        val ok = PeriodicWorkRequestBuilder<SpikeRetryWorker>(15, TimeUnit.MINUTES)
            .setInputData(workDataOf(KEY_ID to "periodic-min", KEY_MAX_ATTEMPTS to 1))
            .addTag(TAG)
            .build()
        Log.i("S2Spike", "S2-6 15dk periodic kabul edildi id=${ok.id} (gerçek tetikleme Doze'a bağlı, kesin değil)")
    }

    /** S2-5: .part temizliği için temsili worker girdisi (gerçek PartFileStore app modülünde). */
    @Test
    fun partFileCleanupDemo() {
        val part = java.io.File(context.cacheDir, "s2_download.bin.part")
        part.writeBytes(ByteArray(1024) { 7 })
        Log.i("S2Spike", "S2-5 part oluşturuldu=${part.exists()} size=${part.length()}")
        val finalFile = java.io.File(context.cacheDir, "s2_download.bin")
        if (part.renameTo(finalFile)) {
            Log.i("S2Spike", "S2-5 rename başarılı final=${finalFile.exists()} part=${part.exists()}")
        }
        // İptal senaryosunda: part.delete(); ilk açılışta PartFileStore.cleanupStale() benzeri tarama.
        val stale = java.io.File(context.cacheDir, "s2_stale.bin.part")
        stale.writeBytes(byteArrayOf(1, 2, 3))
        val cleaned = context.cacheDir.listFiles { f -> f.name.endsWith(".part") }
            ?.count { it.delete() } ?: 0
        Log.i("S2Spike", "S2-5 stale .part temizlendi=$cleaned")
    }

    companion object {
        private const val TAG = "spike-s2"
        const val KEY_ID = "id"
        const val KEY_MAX_ATTEMPTS = "maxAttempts"
    }
}
