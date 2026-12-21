# Synchron Ortak Galeri

Arkadaş grupları için ortak fotoğraf galerisi ve etkinlik paylaşım uygulaması.
Native Android (Kotlin + Jetpack Compose + Material 3). Tasarım kalıpları ve mimari
kararlar için `ortak-galeri-yol-haritasi.md` (yol haritası) dosyasına bakın.

> **APK'yı buradan indir:** GitHub Actions → `Android CI` çalışması → **Artifacts** →
> `app-debug`. Yerel makinede Android Studio kurulu olmak zorunda değildir.

**Teslim tarihi:** `[TARİH — teslim tarihi netleşince doldur]` (aynı alan yol haritası
`ortak-galeri-yol-haritasi.md` §2 ve §9'da da `[TARİH]` olarak durur; ekip tarihi
netleştirince iki yerde birlikte doldurulur).

---

## 1. Modüller

| Modül | Tür | İçerik |
|---|---|---|
| `:domain` | `kotlin("jvm")` (saf Kotlin/JVM) | Modeller, State/Strategy/Observer, portlar, use case'ler. **Android bağımlılığı yoktur**; `android.*` import'u derleme hatası verir. |
| `:app` | Android application | `presentation` (Compose), `data` (backend, upload, proxy, local), `platform` (MediaStore/EXIF/WorkManager), `di` (Hilt). |

Bağımlılık yönü tek yönlüdür: `:app` → `:domain`. Hilt yalnızca `:app/di` içinde bilinir;
`:domain` hiçbir DI framework'ü tanımaz.

Paket iskeleti: `com.example.ortakgaleri.{domain,presentation,data,platform,di}`.

## 2. Gereksinimler ve sürümler

- `minSdk` 29 (Android 10), `targetSdk`/`compileSdk` 35
- Java 17 (CI'da `temurin` 17), Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21
- Compose BOM 2024.10.01 + Material 3, Hilt 2.52 (KSP), Room 2.6.1, WorkManager 2.9.1,
  Coil 2.7.0, `androidx.exifinterface` 1.3.7, coroutines 1.9.0, JUnit 4.13.2, MockK 1.13.13
- Sürümler tek yerde: `gradle/libs.versions.toml`

## 3. APK nasıl indirilir (telefona kurmak için)

1. GitHub'da deponun **Actions** sekmesini açın → `Android CI` çalışmasını seçin
   (her `push`/`pull_request` çalışır, `workflow_dispatch` ile elle de tetiklenebilir).
2. Çalışma sayfasının altındaki **Artifacts** bölümünden `app-debug` dosyasını indirin.
3. ZIP'i açın, içindeki `app-debug.apk` dosyasını telefona kopyalayın.
4. Telefonda "bilinmeyen kaynaklardan kurulum"a izin verip APK'yı açın.

`app-debug` artifact'ı yalnızca testler ve derleme yeşilse üretilir (`if: success()`).

### Test sonuçları CI'da nasıl görülür

- **Özet:** Actions → `Android CI` → ilgili çalışma → `Test + debug APK` işi → adım
  günlüğünde `BUILD SUCCESSFUL` / `BUILD FAILED` ve kırık testlerin adı yazılır.
- **HTML rapor + XML sonuçları:** Aynı çalışmanın **Artifacts** bölümünden `test-reports`
  ZIP'ini indirin (`if: always()`, testler kırmızıyken de yüklenir). İçinde:
  - `domain/build/reports/tests/test/index.html` (ve `testDebugUnitTest` vb. klasörleri)
  - `app/build/reports/tests/<variant>/index.html` — tarayıcıda açılır, geçen/kalan testler
    ve stack trace görünür.
  - `*/build/test-results/` altında ham JUnit XML'leri.
- Kırmızı testin adımı kırmızı işaretlenir; kırık testin adı (`Sınıf > test adı FAILED`)
  adım günlüğünde de görünür; ayrıntılı stack trace için `test-reports` içindeki HTML rapora
  bakın.

## 4. Testler nasıl çalışır

```bash
./gradlew test                # :domain + :app JVM birim testleri (cihaz gerekmez)
./gradlew :domain:test        # yalnızca saf domain testleri
./gradlew :app:testDebugUnitTest
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

Testler JVM'de koşar; Android cihaz/emülatör gerekmez. `:domain` testleri hiçbir Android
sınıfına dokunmaz. `:app` birim testlerinde Android bağımlılıkları MockK ile taklit edilir.

### Backend ailesi sözleşme (contract) testleri

Abstract Factory'nin iki gerçek aileyle kanıtı ortak sözleşme testleriyle yapılır:

- `app/src/test/java/com/example/ortakgaleri/data/backend/MediaStorageContractTest.kt`
  → `InMemoryMediaStorageContractTest` ve `LocalDiskMediaStorageContractTest` aynı testleri koşar:
  upload → download **aynı baytlar**, olmayan anahtar `MediaNotFoundException`,
  süresi dolan nesne `deleteExpired()` ile silinir, upsert idempotency, space izolasyonu.
- `BackendFactoryContractTest.kt`
  → `InMemoryBackendFamilyContractTest` ve `LocalDiskBackendFamilyContractTest`:
  dört servis (`auth`, `storage`, `realtime`, `remote`) aynı aileden gelir ve uçtan uca birlikte çalışır.
- `LocalDiskPersistenceTest`: süreç yeniden başlasa da (aynı dizin üzerinde yeni factory)
  veri, oturum, realtime günlüğü ve kayıtlar durur; `.part` dosyası sızmaz.

Yeni bir aile (örn. Supabase) ancak bu iki sözleşme testini geçerse "gerçek aile" sayılır.

## 5. Backend aileleri (Abstract Factory)

`data/backend/BackendFactory` dört servis üretir: `auth()`, `storage()`, `realtime()`, `remote()`.

| Aile | Rol | Nerede |
|---|---|---|
| `InMemoryBackendFactory` | test ailesi, disk/network yok | `data/backend/inmemory/` |
| `LocalDiskBackendFactory` | demo ailesi, `filesDir/backend` altında kalıcı | `data/backend/localdisk/` |
| Supabase | opsiyonel üçüncü aile — **şimdilik yok** (kapsam dışı) | — |

Seçim tek satırdır: `di/BackendModule.provideBackendFactory`. Varsayılan `LocalDisk`'tir
(internetsiz demo). Aileye özgü hiçbir tip başka yerde referans edilmez.

`LocalDisk` yerleşimi:

```
filesDir/backend/
  auth/session.txt            misafir oturumu
  media/<space>/<media>/      data.bin + meta.txt
  realtime/<topic>.log        olay günlüğü (yeni abone geçmişi tekrar alır)
  remote/records.tsv          medya dizini
```

## 6. CI stratejisi (wrapper kararı)

**Seçilen yol: repoya commit edilmiş Gradle wrapper + `gradle/actions/setup-gradle@v4`.**
Build sorumluluğu GitHub Actions'tadır; yerel makinede Android Studio/JDK kurulu olmak
zorunda değildir. Bu yüzden:

- `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar` ve
  `gradle/wrapper/gradle-wrapper.properties` (Gradle **8.9**) repoda commit edilmiştir.
  Wrapper jar'ı doğrudan Gradle 8.9 kaynağından alınmıştır; CI'da
  `gradle/actions/wrapper-validation@v4` ile doğrulanır.
- CI, Gradle sürümünü `gradle-wrapper.properties` içinden okur; `setup-gradle@v4` yalnızca
  bağımlılık önbelleğini yönetir (explicit `gradle-version` gerekmez).
- `gradlew` çalıştırma izni commit edilmelidir (Linux'ta bu repoda `+x` olarak duruyor).
  Windows'ta izin kaybolursa:
  `git update-index --chmod=+x gradlew` (CI'da ayrıca `chmod +x gradlew` güvenlik adımı var).
- Workflow: `.github/workflows/android.yml` → `./gradlew test` + `./gradlew assembleDebug`,
  ardından `test-reports` ve `app-debug` artifact'ları.

> **Dal adı notu (önemli):** Workflow yalnızca **`main`** dalına `push`'ta otomatik çalışır
> (`on.push.branches: [main]`). Deponuzun varsayılan dalı farklıysa (örn. `master`),
> `git push` sonrası Actions'ta çalışma görünmez. Çözüm: `.github/workflows/android.yml`
> içindeki `on.push.branches` listesine kendi dal adınızı ekleyin
> (örn. `branches: [main, master]`) veya dalı `main` olarak adlandırın. `pull_request`
> tetikleyicisi her dalda çalışır; `workflow_dispatch` için workflow'un varsayılan dalda
> bulunması gerekir.

> **Wrapper izni notu:** `gradlew` dosyasının çalıştırma (`+x`) izni commit'e yansımazsa
> Linux/macOS checkout'larında `./gradlew` "Permission denied" verir. Commit öncesi
> `git update-index --chmod=+x gradlew` çalıştırın; doğrulamak için `git ls-files -s gradlew`
> çıktısı `100755` olmalıdır (CI'da ayrıca `chmod +x gradlew` güvenlik adımı vardır).

Yerel geliştirme isteyenler için: JDK 17 + Android SDK (platform 35, build-tools 35.0.0)
yeterlidir; `ANDROID_HOME`/`local.properties` ayarlanır. Bu adım zorunlu değildir.

## 7. Demo senaryosu (internetsiz, LocalDisk ailesiyle)

Uygulama varsayılan olarak `LocalDiskBackendFactory` ile açılır (`BackendModule`); internet,
sunucu veya hesap gerekmez. Tüm veriler uygulamanın özel klasöründe (`filesDir/backend`,
`filesDir/repository`) durur ve uygulama kapatılıp açılsa da korunur.

1. **Klasör (F1, Composite):** Uygulamayı açın ("Klasörlerim"). "Yeni klasör adı" alanına ad
   yazıp **Oluştur**'a basın; klasöre dokunup **Alt klasör** ile bir alt albüm ekleyin.
   Medya sayısı/boyutu albüm ağacından özyinelemeli hesaplanır.
2. **Etkinlik (F2, State):** Sağ üstte **Etkinlik** → ad ve süre (dakika) girip
   **Etkinliği Başlat**'a basın. Ekranda 6 haneli davet kodu ve geri sayım görünür; süre
   dolunca uzlaştırma (`ReconcileEventsUseCase`) durumu `Ended`/`Expired`'a taşır.
3. **Yükleme (F4/F5, Decorator + Strategy):** **Galeri Aktar** → bir klasör seçin →
   **Galeriden Seç ve Yükle** ile telefondan fotoğraf seçin. Yükleme hattı
   `Thumbnail(Exif(Checksum(Raw)))` sırasıyla çalışır; orijinal baytlar değişmez, SHA-256 ve
   EXIF kayda yazılır.
4. **İkinci oturumda görme (Observer):** Uygulamayı tamamen kapatıp yeniden açın; aynı
   klasörde yüklenen medya listede durur. Aynı oturumda ikinci bir "cihaz" (ikinci ekran /
   yeniden abonelik) klasöre abone olunca `FolderChannel.asFlow()` + backend
   `RealtimeChannel` günlüğü yeni medyayı iletir.
5. **Orijinali indirme (Proxy):** Medya satırındaki **Orijinali İndir**'e basın;
   `OriginalMediaProxy` önce önbelleğe bakar, gerekirse backend'den indirir (`.part` +
   atomik rename), SHA-256'yı doğrular ve `MediaStoreGalleryWriter` ile cihaz galerisine
   yazar; MediaStore yazamazsa `filesDir/downloads/` altına düşer.
6. **İki backend ailesi kanıtı:** Demo `LocalDisk` ailesini kullanır. Testler ise aynı
   `MediaStorageContractTest` + `BackendFactoryContractTest` paketini hem
   `InMemoryBackendFactory` hem `LocalDiskBackendFactory` için koşar (`./gradlew test`).

## 8. Bilinen entegrasyon notları

- `:domain` portu `MediaStorage` **senkron** ve düz string anahtarlıdır
  (`upload/download/delete/exists`). Backend aileleri ise suspend + `MediaKey` + metadata
  API'si sunar (`data/backend/MediaStorage`). İki dünya arasındaki köprü
  `data/upload/BackendMediaStorageAdapter`'dır (Adapter) ve Hilt'te
  `BackendModule.provideDomainMediaStorage` ile bağlanır. Adaptörü çağıran katman ana thread
  dışında çalışmalıdır (WorkManager/IO dispatcher). Adaptörün ve backend ailesinin
  (`MediaKey`/suspend) API'si diğer katmanlarla paylaşıldığı için **sabit tutulmalıdır**;
  değişiklik gerekirse yalnızca ek metot/geriye dönük uyumlu genişletme yapılmalıdır.
- **IO-safe suspend API:** Repository/ViewModel katmanı disk I/O için yeni suspend
  yardımcıları tercih etmelidir:
  `com.example.ortakgaleri.data.backend.uploadSuspend/downloadSuspend/deleteSuspend/existsSuspend`
  (domain `MediaStorage` üzerinde uzantı; `withContext(Dispatchers.IO)` ile çalışır).
  `runBlocking` tabanlı senkron imzalar yalnızca geriye dönük uyumluluk içindir. Realtime
  aboneliğini ana thread'den başlatacak kod `RealtimeChannel.subscribeOnIo(topic)` kullanmalı;
  `AuthService`/`RemoteDataSource` zaten suspend API'dir ve `LocalDisk` ailesinde I/O
  çağrıları `Dispatchers.IO` üzerindedir.
- `di/BackendModule` dosya dizinini doğrudan `Context` yerine `di/AppFilesDirProvider`
  arayüzü üzerinden alır; Android bağlaması `AndroidAppFilesDirProvider` ile Hilt'te yapılır,
  birim testleri fake provider kullanır (Android stub/MockK gerekmez).
- `StoragePolicy.expiresAt` dosya silmenin tek otoritesidir; backend depolama TTL uydurmaz,
  yalnızca verilen `expiresAt`'i saklar ve `deleteExpired()` ile süresi dolanları siler.
- Supabase ailesi kapsam dışıdır (yol haritası §2, "esnek"). Eklendiğinde aynı iki sözleşme
  testini geçirmelidir.
