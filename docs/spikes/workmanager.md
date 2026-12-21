# Spike S2 — WorkManager (T1b.2)

> **Durum: BEKLEMEDE — cihaz doğrulaması yapılmadı.**
> Bu makinede Android cihaz/emülatör ve `adb` yoktur (JDK 17 + Android SDK yalnızca derleme/JVM
> testleri içindir). Aşağıdaki not, yol haritası T1b.2'deki deneylerin cihazda nasıl yapılacağını
> ve WorkManager'ın bu projedeki **tek retry yeri** olduğu sınırını kaydeder. Hiçbir cihaz deneyi
> sonucu "doğrulandı" değildir. Deney malzemesi: `spikes/s2-workmanager/`.

İlgili yol haritası: **G1.3** ("tek WorkManager işi + `Result.retry()` + iptal/`.part` temizliği
mini kontrolü"), **T1b.2**, **T3C.2** ("retry yalnızca WorkManager'da"), **T3C.4** (`.part` +
yeniden adlandırma), **T4.1** (`WorkManagerScheduler`).

## 1. Tasarım sınırı (bu projedeki yeri)

- **WorkManager = motor, mantık değil.** `WorkManagerScheduler` `:app/platform` içindedir ve
  domain'deki `CommandScheduler` portunu uygular. İş mantığı (hangi komutun hangi sırayla
  çalışacağı, `ExpireSweeper`, dosya silme kuralı `StoragePolicy.expiresAt`) domain'dedir.
- **Retry yalnızca WorkManager backoff'udur.** `Result.retry()` döndürülür; `runAttemptCount`
  üst sınırı aşınca `Result.failure()`. **Yükleme decorator zincirinde `RetryUploader` yoktur**
  (zincir: `Thumbnail(Exif(Checksum(Raw)))`). İki yerde retry olmaz.
- **İptal:** `Command.cancel()` çalışan işi durdurur; indirme `.part` dosyasına yazılır, başarıda
  atomik yeniden adlandırılır, iptal/hata/başlangıç temizliğinde `.part` silinir.
- **Periyodik iş:** WorkManager periyodik işlerde en az **15 dakika** aralık ister; Doze/uygulama
  bekleme kısıtları yüzünden zamanlama kesin değildir. Bu yüzden etkinlik durumu yalnızca
  zamanlayıcıya güvenmez: `ReconcileEventsUseCase` açılışta ve ön plana dönüşte `Clock` ile
  uzlaştırır. WorkManager "en iyi çaba" yardımcısıdır.

## 2. Cihazda yapılacak deneyler (hepsi BEKLİYOR)

| ID | Deney | Yöntem | Beklenen / not | Durum |
|---|---|---|---|---|
| S2-1 | 2 dk gecikmeli tek seferlik iş kurup iptal et | `OneTimeWorkRequestBuilder` + `setInitialDelay(2 min)` + `enqueueUniqueWork`; 5 sn sonra `cancelUniqueWork` | İş hiç çalışmaz veya başladıysa iptal edilir; durum `CANCELLED`; kaynak/`.part` temizlenir | ☐ Bekliyor |
| S2-2 | Süreci öldür, işin devam ettiğini doğrula | İş kur → `adb shell am kill com.example.ortakgaleri` (arka plan süreci öldürme) → işin `SUCCEEDED` olmasını bekle/loglara bak | WorkManager kalıcı DB'si sayesinde iş yeniden planlanır ve çalışır | ☐ Bekliyor |
| S2-3 | `am force-stop` davranışı | İş kur → `adb shell am force-stop com.example.ortakgaleri` → bekle → uygulamayı aç | Force-stop uygulamayı "stopped" durumuna alır; iş uygulama tekrar açılana kadar ertelenir/çalışmaz. Rapor için sınır notu | ☐ Bekliyor |
| S2-4 | `Result.retry()` + backoff | Worker her denemede `Result.retry()` dönsün; `runAttemptCount`, `WorkInfo` durumu ve zaman damgalarını logla | Varsayılan backoff `EXPONENTIAL`, 30 sn; ilk deneme 10 sn'den az olamaz. `runAttemptCount >= maxAttempts` olunca `Result.failure()` döndüğünde tekrarlar durur | ☐ Bekliyor |
| S2-5 | İptal edilen indirmede `.part` temizliği | İndirme worker'ı yavaş akışla `.part` dosyasına yazsın; iptal et; ayrıca süreci öldürüp uygulamayı açarak bayat `.part` taramasını tetikle | İptalde `.part` silinir; süreç ölürse ilk açılışta `PartFileStore.cleanupStale()` `.part` dosyasını temizler; tamamlanmış dosya yeniden adlandırılmıştır | ☐ Bekliyor |
| S2-6 | Periyodik iş alt sınırı | `PeriodicWorkRequestBuilder(15, MINUTES)` dışında 5 dk deneyip `IllegalArgumentException` gör | Periyodik işlerde alt sınır 15 dk'dır (flex dahil). Zamanlama kesin değildir; Doze gecikmeleri görülür | ☐ Bekliyor |
| S2-7 | Uygulama yeniden başlatma sonrası `ExistingWorkPolicy.KEEP` | Aynı unique adla ikinci kez `enqueueUniqueWork` çağır | Var olan iş çoğaltılmaz; tek kayıt | ☐ Bekliyor |
| S2-8 | `CoroutineWorker` iptali (`onStopped` / `finally`) | İş çalışırken `cancel` çağır; `.part` silme kodunun çalıştığını doğrula | Coroutine iptalinde `finally` bloğu çalışır; `isStopped` doğru; kaynak sızıntısı yok | ☐ Bekliyor |

## 3. Çalıştırma adımları (cihaz bağlanınca)

1. `spikes/s2-workmanager/androidTest/WorkManagerSpikeTest.kt` dosyasını geçici olarak
   `app/src/androidTest/java/...` altına kopyala (veya mini spike modülüne al).
2. `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=...WorkManagerSpikeTest`
3. Logları topla: `adb logcat -s S2Spike`; süreç öldürme adımlarını §2 tablosundaki `adb`
   komutlarıyla ayrı ayrı yap; `adb shell dumpsys jobscheduler | grep ortakgaleri` ile
   JobScheduler durumunu not et.
4. Sonuçları bu tabloya **Geçti / Kaldı / Kısmi** + cihaz/API notuyla işle.

## 4. Uygulamadaki karşılıkları

- `platform/WorkManagerScheduler.kt`: `CommandScheduler` portunun WorkManager uygulaması
  (`schedule` → `OneTimeWorkRequest` + `enqueueUniqueWork(..., KEEP)` + `workDataOf(commandId,
  maxAttempts)`; `cancel` → `cancelUniqueWork`; `EXPONENTIAL` backoff en az 10 sn).
- `platform/CommandWorker.kt`: `CoroutineWorker`; `CommandWorkerBridge.executor` üzerinden
  `CommandExecutor` çağırır. Başarıda `Result.success()`, hata halinde
  `runAttemptCount + 1 >= maxAttempts` ise `Result.failure(...)`, değilse `Result.retry()`.
  `CancellationException` yakalanınca `NonCancellable + Dispatchers.IO` içinde
  `executor.cancel(commandId)` çağrılıp istisna yeniden fırlatılır. `StoreCommandExecutor`
  `CommandStore.pending()` + `CommandFactory.create(record).execute()` kullanır.
- `data/local/PartFileStore.kt`: `<hedef>.part` yazımı, atomik `rename`, iptal/hata/başlangıç
  temizliği (`cleanupStale`) ve kök dışına çıkma koruması.
- `data/local/RoomCommandStore.kt` / `CommandRecordEntity` / `CommandDao`: komut kayıtları
  Room'da kalıcıdır; süreç ölse de `CommandFactory` kayıttan komutu yeniden üretebilir.
- JVM'de `CommandWorker.shouldRetry`, `WorkManagerScheduler.uniqueWorkName`, `PartFileStore`
  ve `RoomCommandStore` davranışları birim testleriyle doğrulanır; gerçek WorkManager çalışma
  zamanı (§2) cihazda bekler.

## 5. Bulguların işleneceği yer

- Bu tablo + `docs/ROADMAP.md` T1b.2 onay kutusu.
- `docs/spikes/mediastore.md` §5 ile birlikte varsa `docs/ROADMAP.md` §5 güncellemesi.
- `.part`/retry davranışıyla ilgili sınırlar `docs/pattern-decisions.md`'ye (Command/Proxy
  bölümleri) not edilir.
