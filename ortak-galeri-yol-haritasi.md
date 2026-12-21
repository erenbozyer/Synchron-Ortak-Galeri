# Synchron Ortak Galeri — Proje Yol Haritası (Final)

> **Bu dosya nasıl kullanılır:** Repo'ya `docs/ROADMAP.md` olarak koy. Masaüstü uygulamasında sohbete `@docs/ROADMAP.md` ile ekleyip hangi görevi istediğini yaz.
> Örnek: `@docs/ROADMAP.md Faz 2'yi (T2.1–T2.5) uygula.`
> Görevler `T<faz>.<no>` ile numaralıdır. Her faz için ortak "Bitti sayılır" kriteri §9'un başındadır.

---

## 1. Proje özeti

- **Ne:** Arkadaş grupları için ortak fotoğraf galerisi ve etkinlik paylaşım uygulaması. Kalıcı ortak klasörler, zaman ayarlı etkinlik odaları, orijinal kalite + EXIF koruma; hızlı ayıklama (esnek hedef).
- **Neden:** Yazılım Tasarımı ve Mimarisi dersi projesi. Değerlendirilen şey **tasarım kalıplarının doğru yerde kullanımı** ve **UML diyagramlarının koda uyumu**. Özellik sayısı ikinci planda.
- **Platform:** Native Android (Kotlin + Jetpack Compose). APK, GitHub Actions ile üretilir.
- **İlke:** Önce sorun, sonra kalıp. Kalıp yalnızca gerçek bir sorunu çözüyorsa kullanılır. Dil veya DI zaten karşılıyorsa "kalıp ekledim" diye sayılmaz, rapora not düşülür.

## 2. Kapsam ve asgari teslim çizgisi

| Katman | İçerik |
|---|---|
| **Asgari teslim** (bu çizgi altına inme) | F1 Ortak klasörler (roller, alt albüm) · F2 Etkinlik modu · F3 İki depolama modu · F4 Kayıpsız kalite + EXIF · F5 Önizleme + isteğe bağlı orijinal |
| **Esnek** (zaman kalırsa, bu sırayla) | F7 Swipe ile ayıklama · F9 Kopya/bulanık filtresi · F10 Emoji reaksiyon + "En İyi 10" · F6-lite (2 dk iptal penceresi) · Supabase adaptörü |
| **Kapsam dışı** (rapora "gelecek çalışma" olarak yaz) | **Video** (MVP yalnızca fotoğraf: JPEG/HEIC) · F8 yüz kümeleme · Yan Yana Modu (P2P) · MP4 özet · web misafir arayüzü · release imzalama / Play Store |

**Asgari teslim şunları içerir:**
- 7 kalıp kodda ve testli: Composite, State, Strategy, Decorator, Proxy, Observer, Abstract Factory (+ Adapter). Abstract Factory iki gerçek backend ailesiyle kanıtlanır: `InMemoryBackendFactory` (test) + `LocalDiskBackendFactory` (demo).
- 8 diyagram (§8'de "asgari" işaretli).
- İzlenebilirlik matrisi (§8).
- CI'dan çıkan çalışan APK ve demo senaryosu.
- Güvenlik/gizlilik bölümü (§10).

**Asgari teslim tarihi: `[TARİH — teslim tarihi netleşince doldur]`.** Bu tarihe kadar asgari çizgi bitmediyse esnek maddelerin hiçbirine başlanmaz.

**Süre notu:** §9'daki faz süreleri insan temposuyla yazılmıştır. Teslim 2 gün sonraysa §9'un başındaki **"2 günlük hızlı sprint"** kesiti kullanılır. Bu kesit asgari çizginin inceltilmiş halidir: aynı 7 kalıp (InMemory + LocalDisk iki backend ailesi dahil) ve 8 diyagram hedeflenir; UI ve EXIF/MediaStore yazımı sadeleştirilir. 2 gün en iyi durum senaryosudur; tampon yoktur ve tam MVP değildir.

## 3. Teknik kararlar

| Konu | Karar |
|---|---|
| Dil / UI | Kotlin + Jetpack Compose + Material 3 |
| Modüller | **`:domain`** (saf Kotlin/JVM modülü, Android bağımlılığı derleyici tarafından engellenir) ve **`:app`** (presentation + data + platform + di) |
| Mimari stil | MVVM + Clean katmanlar. Bağımlılıklar içe doğru: `:app` → `:domain`. |
| `minSdk` | 29 (Android 10). Scoped storage tek model olur. |
| DI | Hilt, bağlamalar yalnızca `:app/di` içinde. `:domain` DI framework'ünü bilmez. |
| Yerel veri | Room: önbellek ve kalıcı komut kayıtları |
| Arka plan işi | WorkManager: yalnızca çalıştırma/zamanlama adaptörü (bkz. §5) |
| Tek doğru kaynak | Repository (Room önbelleği + uzak kaynak) → `StateFlow`. UI başka yerden durum tutmaz. |
| Görsel yükleme | Coil |
| EXIF | `androidx.exifinterface` |
| Galeriye yazma | `MediaStore` (`DATE_TAKEN` + orijinal baytlar) |
| Eşzamanlılık | Coroutines + Flow |
| Backend | Soyut arayüzlerin arkasında. `InMemory` (test) ve `LocalDisk` (demo) aileleri; Supabase opsiyonel üçüncü aile. |
| Test | JUnit + MockK. `:domain` testleri cihaz gerektirmez. |
| CI / Build | **Build sorumluluğu GitHub Actions'tadır:** test + debug APK + test raporu artifact. Yerel Android Studio zorunlu değil; APK artifact'tan indirilir. |
| Dil kuralı | Kod, sınıf ve fonksiyon adları İngilizce. Dokümanlar Türkçe. |

## 4. Modül ve paket yapısı

```
:domain  (kotlin("jvm") — android.* import'u derlenmez)
└── com.example.ortakgaleri.domain
    ├── model/       GalleryNode, Album, MediaItem, Space, Event, EventSchedule, Member, Role, LumaMatrix
    ├── state/       EventState + Scheduled/Active/Ended/Expired (saf)
    ├── strategy/    StoragePolicy, QualityCheck, EngagementScorer
    ├── observer/    Observer, Subject, Subscription, domain olayları
    ├── command/     Command, CommandQueue, CommandStore, CommandFactory     (esnek faz)
    ├── port/        ImageSampler, Clock, ExifReader, MediaStorage ... (platforma/arka uca açılan portlar)
    ├── repository/  Repository arayüzleri
    └── usecase/     UploadMediaUseCase, EventLifecycleService, ReconcileEventsUseCase, ExpireSweeper ...

:app
└── com.example.ortakgaleri
    ├── presentation/  Compose ekranları, ViewModel'ler, navigation, Subject.asFlow() adaptörü
    ├── data/
    │   ├── backend/   BackendFactory + inmemory/ + localdisk/ (+ supabase/ opsiyonel)
    │   ├── upload/    MediaUploader + decorator'lar
    │   ├── proxy/     OriginalMediaProxy, AccessControlProxy
    │   └── local/     Room (DAO, entity)
    ├── platform/      MediaStoreGalleryWriter, ExifInterfaceReader, BitmapImageSampler, WorkManagerScheduler
    └── di/            Hilt modülleri
```

**Kurallar:**
- `:domain` içine `android.*` girmez. Piksel, dosya ve zaman işi portlar üzerinden yapılır.
- Zaman her yerde `Clock` portundan gelir.
- Opsiyonel: `data` ayrı modül olabilir, ama iki modül yeterlidir.

## 5. Sorumluluk sınırları (çakışma olmasın diye)

| Konu | Tek sahibi | Not |
|---|---|---|
| Komut kuyruğu ve kalıcılık | `CommandQueue` + `CommandStore` (Room) + `CommandFactory` | Süreç ölse de kayıtlar durur; `CommandFactory` kayıttan komutu yeniden üretir |
| Çalıştırma ve zamanlama | `WorkManagerScheduler` (platform adaptörü) | `CommandScheduler` portunu uygular. WorkManager mantık değil, yalnızca motordur. |
| **Retry** | **Yalnızca WorkManager backoff** (`Result.retry()`, `runAttemptCount` ile üst sınır) | Decorator hattında `RetryUploader` **yok**. İki yerde retry olmaz. |
| İptal | `Command.cancel()` | Çalışan işi durdurur, yarım dosyayı (`*.part`) siler. İndirme `.part`'a yazılır, bitince yeniden adlandırılır. |
| Yükleme idempotency | İstemci üretimli `media_id` (UUID, yüklemeden önce Room'a yazılır) + SHA-256 | Aynı komut iki kez çalışsa backend'de `upsert` olur, çift kayıt oluşmaz |
| Event durumu | `EventState` **saf**: yalnızca "şimdi hangi durumdayım" hesaplar | Bildirim, kalıcılık, temizlik `EventLifecycleService` tarafından yapılır (state içinde yan etki yok) |
| Zaman uzlaştırma | `ReconcileEventsUseCase` | Uygulama açılışında ve ön plana dönüşte `Clock` ile durumu hesaplar. Cihaz kapalıyken süre dolduysa ilk açılışta `Ended`/`Expired`'a geçer. WorkManager zamanlayıcı değil, en iyi çaba yardımcısıdır (periyodik iş en az 15 dk, Doze gecikmeleri). |
| **Dosya silme** | **Yalnızca `StoragePolicy.expiresAt`** | Bkz. aşağıdaki K-1 kararı |
| EXIF | Yükleme anında okunur, medya kaydına JSON olarak yazılır | Orijinal dosya **bayt bayt değişmez**; EXIF zaten dosyanın içindedir. Metadata yalnızca sıralama/harita için. |
| Observer | Domain: GoF `Subject`/`Observer`. UI: `Subject.asFlow()` adaptörü | Tek mekanizma değil, katman farkı. Abonelik `awaitClose` ile kapanır (sızıntı yok). |

**K-1 (Event `Expired` ile `StoragePolicy` TTL'si ilişkisi):**
- `StoragePolicy.expiresAt(uploadedAt, space)` dosya silmenin **tek otoritesidir**. `TemporaryPolicy` klasör için `uploadedAt + 72 saat`, etkinlik odası için `etkinlik bitişi + 24 saat` döner. `PermanentArchive` `null` döner.
- `EventState.Expired`, `now >= schedule.expiresAt` (o da aynı politikadan türetilir) olduğunda salt-okunur bir durumdur: erişimi kapatır ve UI'da gösterir.
- `PermanentArchive` etkinlikte `expiresAt == null` olduğundan oda hiç `Expired` olmaz, `Ended`'da kalır (arşiv).
- Silmeyi state değil `ExpireSweeper` use case'i yapar. Gerçek backend'de silmenin asıl sahibi sunucu tarafı (cron/lifecycle) olur.

## 6. Tasarım kalıpları haritası

### Asgari çekirdek (7)

| Kalıp | Yer | Çözdüğü sorun | Çeşitlilik kanıtı (≥2 gerçek uygulama) | Özellik |
|---|---|---|---|---|
| **Composite** | `GalleryNode` ← `Album`, `MediaItem` | Klasör > alt albüm > medya ağacına tek arayüzle davranmak | `Album` (iç düğüm) + `MediaItem` (yaprak), özyinelemeli sayım/boyut | F1 |
| **State** | `EventState` | Aynı işlem duruma göre farklı davranır | 4 durum sınıfı, her biri farklı `canUpload`/`canDownload` | F2 |
| **Strategy** | `StoragePolicy` | Depolama modu if/else olmasın, yeni mod eklenebilsin | `TemporaryPolicy`, `PermanentArchive` | F3 |
| **Decorator** | Yükleme hattı: `Thumbnail(Exif(Checksum(Raw)))` | Yükleme adımları bağımsız ve kombinlenebilir | 3 decorator + çekirdek `RawUploader` | F4, F5 |
| **Proxy** | `OriginalMediaProxy` (virtual + caching), `AccessControlProxy` (protection) | Orijinal ancak istenince inmeli; rol kontrolü gerçek nesneden ayrı | 2 farklı proxy türü | F5, F1 |
| **Observer** | `FolderChannel` (Subject) → ViewModel'ler | Yeni medya/reaksiyon gelince tüm "cihazlar" güncellenir | ≥2 abone tipi (galeri listesi, rozet sayacı) | F1 |
| **Abstract Factory + Adapter** | `BackendFactory` → `AuthService`, `MediaStorage`, `RealtimeChannel`, `RemoteDataSource` | Uyumlu servis ailesi, sağlayıcı değişimi | `InMemoryBackendFactory` (test) + `LocalDiskBackendFactory` (demo); ortak **contract testleri** (`MediaStorageContractTest` vb.) iki aileye de uygulanır | altyapı |

### Esnek kalıplar (asgari çizgi bittikten sonra)

| Kalıp | Yer | Not |
|---|---|---|
| **Command** | `DownloadCommand`, `UploadCommand`, `CommandQueue` | Swipe (F7) ve iptal penceresi (F6-lite). §5'teki sınırlara uyar. |
| **Strategy (ikinci kullanım)** | `QualityCheck`: `PerceptualHashDuplicateCheck`, `LaplacianBlurCheck`. `EngagementScorer`: `WeightedEngagementScorer` (indirme×3 + emoji×1), `MostDownloadedScorer` | UI'da "sırala: en çok reaksiyon / en çok indirilen" seçimi. Tek implementasyonlu Strategy yazılmaz. |
| **Factory Method + Builder** | `SpaceFactory` (Folder/Event), `EventBuilder` | Kotlin named argument Builder'ı büyük ölçüde gereksiz kılar. Yalnızca 7'den fazla opsiyonel alan ve doğrulama (bitiş > başlangıç) olduğu için savunulabilir. |

### Dil / DI ile karşılanıyor (kalıp sayılmaz, rapora not)

- **Singleton:** Hilt `@Singleton` kapsamı GoF Singleton değildir. `CommandQueue`/`SessionManager` DI ile tek örnek olur.
- **Flyweight:** Kotlin `enum`/`object` paylaşımı zaten bunu sağlıyor. Elle `ReactionType` fabrikası yazılmaz.
- **Facade:** `UploadMediaUseCase` fiilen facade görevi görür. Ayrı `TransferFacade` sınıfı yazılmaz.

### Bilerek kullanılmayanlar

Prototype (kopyalanacak nesne yok), Bridge (bağımsız iki hiyerarşi yok). Raporda gerekçesiyle belirt.

## 7. Tasarım notları (kod şablonu yok)

> Bu dosya kod şablonu dayatmaz; sınıf sorumluluklarını ve davranış sınırlarını tanımlar. Kod serbestçe yazılabilir; yeter ki §5'teki sınırlar ve §6'daki kalıp rolleri korunsun.

- **Composite:** `GalleryNode` ortak arayüzü `id`, `name`, `mediaCount()`, `totalSizeBytes()` taşır. `Album` immutable snapshot'tır; `withChild` yeni kopya döner. Tek doğru kaynak repository + `StateFlow`'dur; UI'a mutasyona açık liste verilmez.
- **State:** `EventSchedule(start, end, expiresAt?)` (`expiresAt == null` = hiç silinmez). `EventState` saftır: `canUpload()`, `canDownload()`, `advance(now, schedule)`. Geçişi `EventLifecycleService` orkestre eder; `Clock` enjekte edilir.
- **Strategy:** `StoragePolicy` `bucket` ve `expiresAt(uploadedAt, space): Instant?` sunar; `TemporaryPolicy` ve `PermanentArchive` uygulamaları vardır. Esnek fazda `QualityCheck` ve iki skorlayıcı eklenir.
- **Görüntü örnekleme (esnek faz):** `LumaMatrix(width, height, data)` domain tipidir; `ImageSampler.luma(photo, targetSize)` portunun uygulaması `:app/platform/BitmapImageSampler`'dır. pHash ve Laplacian `LumaMatrix` üzerinde test edilir; `Bitmap` domain'e sızmaz.
- **Observer:** Domain'de GoF `Observer<T>`, `Subscription`, `Subject<T>` bulunur; `FolderChannel : Subject<FolderEvent>`'dir. UI adaptörü `Subject.asFlow()` `callbackFlow` + `awaitClose` ile aboneliği kapatır (sızıntı yok).
- **Decorator:** `MediaUploader` tek yükleme arayüzüdür; zincir `ThumbnailUploader(ExifExtractingUploader(ChecksumUploader(RawUploader(storage))))` sırasındadır. `ChecksumUploader` SHA-256 üretir; retry zincirde yoktur.
- **Abstract Factory:** `BackendFactory` dört servis ailesi üretir (`auth`, `storage`, `realtime`, `remote`). `InMemoryBackendFactory`, `LocalDiskBackendFactory` ve opsiyonel `SupabaseBackendFactory` aynı `MediaStorageContractTest` sözleşmesinden geçer (upload → download aynı baytlar, olmayan anahtar hata verir, süresi dolan nesne silinir).
- **Command (esnek faz):** `Command` üzerinde `id`, `execute()`, `cancel()` vardır. `CommandStore` (`save`, `pending`, `remove`) Room'da kalıcıdır; `CommandScheduler` (`schedule`, `cancel`) portunu WorkManager uygular; `CommandFactory` kayıttan komutu yeniden üretir.
- **Portlar:** `Clock`, `IdGenerator`, `ExifReader`, `MediaStorage`, `ImageSampler`, `CommandScheduler` gibi portlar domain'de tanımlanır; Android uygulamaları `:app/platform` veya `:app/data` içinde kalır.

## 8. Diyagram planı (`docs/diagrams/*.puml`, PlantUML)

| Dosya | İçerik | Öncelik |
|---|---|---|
| `usecase.puml` | Aktörler: Üye, Yönetici, Misafir, Zamanlayıcı (sistem). Yaklaşık 12–14 use case. "Fotoğraf Yükle" `«include»` "EXIF Oku", "Önizleme Üret". | **asgari** |
| `class-domain.puml` | Composite + State + Observer | **asgari** |
| `class-transfer.puml` | Decorator + Strategy (StoragePolicy) + Proxy (esnek fazda Command eklenir) | **asgari** |
| `class-infra.puml` | Abstract Factory + Adapter (iki aile + contract test) | **asgari** |
| `state-event.puml` | Event yaşam döngüsü, geçiş koşulları, K-1 | **asgari** |
| `seq-upload.puml` | Yükleme: decorator hattı → storage policy → realtime bildirim | **asgari** |
| `seq-preview-original.puml` | Önizleme gezinti ve orijinal indirme (Proxy) | **asgari** |
| `seq-event-end.puml` | Zamanlayıcı/uzlaştırma → State geçişi → bildirim → silme (K-1) | **asgari** |
| `seq-guest-join.puml` | Kodla misafir katılımı | esnek |
| `seq-swipe-save.puml` | Swipe-to-save (Command kuyruğu) | esnek |
| `component.puml` | Android uygulaması, backend servisleri, GitHub Actions → APK | esnek |

**Kurallar:**
- Class diyagramlarında her sınıfın üstüne kalıp rolünü yaz (`«Subject»`, `«ConcreteState»`, `«Decorator»` …).
- Sequence diyagramlarında ilgili mesajların kalıp rolünü not düş.
- Diyagramlar rapora SVG/PNG olarak render edilir (T5.3).

### İzlenebilirlik matrisi (`docs/pattern-decisions.md` içinde, Faz 1'de iskeleti açılır)

| Kalıp | Sınıf / dosya | Birim testi | Diyagram | Özellik |
|---|---|---|---|---|
| Composite | `domain/model/Album.kt` | `AlbumTest` | `class-domain.puml` | F1 |
| State | `domain/state/EventState.kt` | `EventStateTest` | `class-domain.puml`, `state-event.puml` | F2 |
| Strategy | `domain/strategy/StoragePolicy.kt` | `StoragePolicyTest` | `class-transfer.puml` | F3 |
| … | … | … | … | … |

Bu tabloya her kalıp eklenirken sınıf adı, test adı ve diyagram dosya adı **birebir** yazılır. Sınıf adı değişirse aynı commit'te `.puml` ve matris güncellenir. İsteğe bağlı (T5.2): CI'da `scripts/check-uml-names.sh` ile `.puml` içindeki sınıf adlarının kodda var olduğunu doğrulayan basit kontrol.

---

## 9. Yol haritası

> Süreler tek kişi için, AI desteği olmadan kaba tahmindir. AI ile kısalan kısım kod yazımıdır. Kısalmayan kısımlar: Android Studio/Gradle kurulumu, telefonda doğrulama, diyagram–kod eşleştirme, rapor. Teslim tarihi netleşince güncellenir.

### 2 günlük hızlı sprint (AI destekli kesit)

**Bitti denebilmesi için iki gün sonunda şunlar olmalı:**
- CI'dan inen APK telefonda açılıyor.
- 7 kalıp kodda ve birim testli (Abstract Factory için `InMemoryBackendFactory` + `LocalDiskBackendFactory` iki aile dahil).
- 8 asgari diyagram çizilmiş ve koda uyumlu.
- 3 ekranlık minimal demo çalışıyor.
- Rapor taslağı yazılmış.

F7, F9, F10, F6-lite, Supabase, Command kuyruğu, QR ve gerçek anonim auth **sprint dışıdır**.

**Varsayım:** Kodun çoğunu AI yazar. Sizin zamanınız telefonda/emülatörde doğrulamaya, AI çıktısını gözden geçirmeye, diyagram–kod eşleştirmeye ve rapora gider. Günde yaklaşık 10–12 saat odaklı çalışma gerekir; LocalDisk eklenince gün 2 toplamı 12–13 saate çıkabilir. Bu en iyi durum senaryosudur; 2 gün garantili değildir, yetmezse "Kesme sırası" uygulanır.

**Gün 1 — tasarım, iskelet, saf domain**
- [ ] **G1.1** (~2 sa) AI'a `usecase.puml`, `class-domain.puml`, `state-event.puml`, `class-transfer.puml` ürettir ve kontrol et. (T0.3, T1.1–T1.3'ün kısaltılmışı; sınıf adları buradan gelir, kod bunlara uyar.)
- [ ] **G1.2** (~2 sa) T2.1, T2.2 (minimal), T2.4: `:domain` + `:app`, Hilt, boş ana ekran, CI. İlk APK CI'dan inmeli.
- [ ] **G1.3** (paralel, telefonda 1–2 sa) **T1b.1 (Spike S1: MediaStore/EXIF), ana projenin içinde, ayrı proje açmadan.** S2'nin tamamı sprintte yapılmaz; tek WorkManager işi + `Result.retry()` + iptal/`.part` temizliği mini kontrolü yapılır.
- [ ] **G1.4** (~4–5 sa) `:domain` saf kod + testler: T3A.1 Composite, T3A.2 AccessControlProxy, T3B.1 State, T3B.2 uzlaştırma, T3B.3 ExpireSweeper, T3C.1 StoragePolicy, `Subject`/`Observer` (T3A.3'ün domain kısmı). `./gradlew :domain:test` yeşil.

*Gün 1 çıkışı:* CI yeşil, domain testleri yeşil, 4 diyagram, spike notu.

**Gün 2 — veri, minimal UI, EXIF, diyagram ve rapor**
- [ ] **G2.1** (~4 sa) T2.3 (`InMemoryBackendFactory` + contract testleri), T3C.6 (`LocalDiskBackendFactory` + iki aileye contract testleri), T3C.2 (Decorator hattı), T3C.3 (idempotency), T3C.4 (`OriginalMediaProxy`).
- [ ] **G2.2** (~3–4 sa) Minimal UI: (1) klasör listesi + detay (alt albüm), (2) etkinlik başlat + geri sayım, (3) galeriden seç → yükle → ikinci oturumda gör (`Subject.asFlow()`) → orijinali indir. İndirme `MediaStore`'a yazım spike bulgusuna göre (T3C.5); olmadıysa dosya uygulama klasörüne iner ve rapora not düşülür.
- [ ] **G2.3** (~3 sa) Kalan diyagramlar: `class-infra`, `seq-upload`, `seq-preview-original`, `seq-event-end`. İzlenebilirlik matrisi. SVG/PNG render.
- [ ] **G2.4** (~2 sa) Rapor taslağı (§10 dahil), telefonda uçtan uca demo, CI yeşil kontrolü.

*Gün 2 çıkışı:* §9'un ortak "Bitti sayılır" kriteri.

**Kesme sırası** (zaman yetmezse bu sırayla at):
1. Gerçek `MediaStore` yazımı → uygulama klasörüne indir, rapora "gelecek çalışma" notu.
2. Gerçek WebP thumbnail → basit küçültülmüş JPEG.
3. UI'da canlı Observer demosu → yalnızca birim test.
4. `AccessControlProxy` ekran entegrasyonu → yalnızca birim test.

**LocalDisk sprintte zorunlu:** `LocalDiskBackendFactory` (~1 saat) G2.1'e dahildir; Abstract Factory'nin iki gerçek aileyle kanıtlanması için çıkarılmaz. `InMemory` test, `LocalDisk` demo ailesidir.

**AI ile çalışma düzeni:**
1. Önce diyagram ve arayüzler, sonra implementasyon. Sınıf adları diyagramdan gelir, sonradan uyum sorunu çıkmaz.
2. Her seferinde tek görev ver (`G1.4'ü uygula`). Tüm sprinti tek prompta verme.
3. "Bitti" demenin şartı: test yeşil + CI yeşil + telefonda deneme. AI'ın "tamamlandı" demesi yeterli değildir.
4. Gün sonunda matris ve diyagram tutarlılığını bir kez tara.

**Her faz için ortak "Bitti sayılır":**
1. Çalışan APK, CI'dan indirilip telefonda açılıyor.
2. Fazın demo adımı yazılı ve çalışıyor.
3. İlgili birim testler yeşil.
4. Eklenen/değişen sınıflar `.puml` ve izlenebilirlik matrisiyle tutarlı.

### Faz 0 — Kapsam kilidi (1 gün)

- [ ] **T0.1** §2'deki kapsamı ve asgari teslim çizgisini onayla, `[TARİH]` alanını doldur.
- [ ] **T0.2** `docs/user-stories.md`: rol başına 3–5 kullanıcı hikâyesi.
- [ ] **T0.3** `docs/diagrams/usecase.puml`

### Faz 1 — Tasarım, uygulama kodu yok (4–5 gün)

- [ ] **T1.1** `class-domain.puml` (Composite + State + Observer)
- [ ] **T1.2** `state-event.puml` (K-1 kuralıyla)
- [ ] **T1.3** `class-transfer.puml` ve `class-infra.puml`
- [ ] **T1.4** `seq-upload`, `seq-preview-original`, `seq-event-end`
- [ ] **T1.5** `docs/pattern-decisions.md`: her kalıp için *sorun → kalıp → neden → alternatif → kullanılmasaydı ne olurdu* + izlenebilirlik matrisi iskeleti
- [ ] **T1.6** Güvenlik ve gizlilik bölümünün (§10) taslağı

### Faz 1b — Riskli noktalar için spike (1–2 gün, atılabilir kod)

Normal planda ana projeye girmeyen, `spikes/` altında küçük bir Android projesi kullanılır. 2 günlük sprintte ayrı proje kurulumuyla vakit kaybetmemek için S1 ana projede geçici olarak yapılır (G1.3). Sonuçlar `docs/spike-notes.md` içine yazılır ve gerekirse §5 güncellenir.

- [ ] **T1b.1 (S1 — MediaStore/EXIF)** Gerçek telefonda:
  - (a) Fotoğrafı klasik `MediaStore` URI'si ve Photo Picker ile seç, `ACCESS_MEDIA_LOCATION` + `MediaStore.setRequireOriginal()` ile `GPSLatitude/Longitude` ve `DateTimeOriginal` okunabiliyor mu bak. İki yol GPS açısından farklı davranabilir, hangisini kullanacağımıza spike karar verir.
  - (b) Orijinal baytları değiştirmeden kopyala ve SHA-256 eşitliğini doğrula.
  - (c) `MediaStore`'a `DATE_TAKEN` ile yaz, galeride doğru gün/saatte göründüğünü ve haritada konum çıktığını doğrula.
  - (d) JPEG ve HEIC için ayrı ayrı dene.
- [ ] **T1b.2 (S2 — WorkManager)**
  - 2 dk gecikmeli iş kur, iptal et.
  - Süreci öldürüp işin devam ettiğini doğrula.
  - `Result.retry()` backoff davranışını gör.
  - İptal edilen indirmede `.part` temizliğini sına.
  - Periyodik işlerin 15 dk alt sınırını not et.

### Faz 2 — İskelet + CI (2 gün)

- [ ] **T2.1** Kotlin + Compose projesi kur (`minSdk 29`). **`:domain` modülünü `kotlin("jvm")` olarak ayır**, `:app` buna bağımlı olsun. §4'teki paket iskeletini kur. (Yerel Android Studio zorunlu değil; iskelet dosyalarla da kurulabilir, build GitHub Actions'tan alınır.)
- [ ] **T2.2** Hilt, Navigation Compose, tema, boş ana ekran ("Klasörlerim").
- [ ] **T2.3** `BackendFactory` arayüzleri + `InMemoryBackendFactory` + contract test iskeleti.
- [ ] **T2.4** GitHub Actions workflow (§11). `gradlew` çalıştırma izniyle commit edilir.
- [ ] **T2.5** README: "APK nasıl indirilir" ve "testler nasıl çalışır".

### Faz 3 — Asgari teslim: dikey dilimler (7–9 gün)

**3A — Klasörler (F1): Composite, Proxy, Observer**
- [ ] **T3A.1** `GalleryNode` / `Album` / `MediaItem` (immutable) + testler (özyinelemeli sayım ve boyut)
- [ ] **T3A.2** `Role` (Admin/Uploader/Viewer) + `AccessControlProxy` + testler (viewer yükleyemez/silemez)
- [ ] **T3A.3** `Subject`/`Observer`, `FolderChannel`, `Subject.asFlow()`; iki "cihaz" simülasyonuyla abonelik testi (abonelik kapanınca bildirim gelmez)
- [ ] **T3A.4** Ekranlar: klasör listesi, detay, alt albüm, medya ekleme
- [ ] **T3A.5** Davet: 6 haneli kod ile klasöre katıl (süre ve deneme sınırıyla, §10)

**3B — Etkinlik (F2): State**
- [ ] **T3B.1** `EventState` dört durum (saf) + `Clock` ile geçiş testleri (sınır anları dahil)
- [ ] **T3B.2** `EventLifecycleService` (yan etkiler) + `ReconcileEventsUseCase` (açılışta uzlaştırma) + testler (cihaz kapalıyken süre dolması)
- [ ] **T3B.3** `ExpireSweeper` (K-1: silme yalnızca `StoragePolicy.expiresAt`'e göre)
- [ ] **T3B.4** Anonim misafir girişi, kodla katılım
- [ ] **T3B.5** Ekranlar: etkinlik başlat, kod gösterimi, geri sayım

**3C — Transfer (F3, F4, F5): Strategy, Decorator, Proxy, Abstract Factory**
- [ ] **T3C.1** `StoragePolicy`: `TemporaryPolicy` / `PermanentArchive` + testler
- [ ] **T3C.2** Yükleme hattı: `RawUploader`, `ChecksumUploader`, `ExifExtractingUploader`, `ThumbnailUploader` (~50 KB WebP). Yükleme `UploadMediaUseCase` → hat → WorkManager (retry yalnızca burada).
- [ ] **T3C.3** İstemci üretimli `media_id` + idempotent yükleme testi (aynı yükleme iki kez çalışınca tek kayıt)
- [ ] **T3C.4** `OriginalMediaProxy`: galeride yalnızca thumbnail, tam ekran/indir deyince orijinal + cache. İndirme `.part` + yeniden adlandırma.
- [ ] **T3C.5** `MediaStoreGalleryWriter` (spike S1 bulgularına göre). **Test: yüklenen orijinal ile indirilen dosyanın SHA-256 eşitliği.**
- [ ] **T3C.6** `LocalDiskBackendFactory` + iki aileye uygulanan contract testleri yeşil

**Asgari teslim kontrol noktası (`[TARİH]`):**
- [ ] 7 kalıp kodda, her biri için en az bir birim test var (Abstract Factory'de InMemory + LocalDisk iki aile).
- [ ] §8'deki 8 asgari diyagram tamam ve koda uyumlu.
- [ ] İzlenebilirlik matrisi eksiksiz.
- [ ] CI yeşil, APK indirilebilir, demo senaryosu (InMemory/LocalDisk ile internetsiz) yazılı ve denenmiş.
- [ ] §10 rapor bölümü yazılı.

### Faz 4 — Esnek özellikler (5–7 gün; yalnızca kontrol noktası geçildiyse)

Sıra: F7 → F9 → F10 → F6-lite. Her biri bağımsız, yarım kalırsa rapora "gelecek çalışma" olarak yazılır.

- [ ] **T4.1** Command altyapısı: `CommandQueue` + `CommandStore` (Room) + `CommandFactory` + `WorkManagerScheduler`. §5 sınırlarına uyar.
- [ ] **T4.2** Swipe ekranı (F7): sağ = `DownloadCommand`, sol = pas. Üçerli paralel indirme.
- [ ] **T4.3** `ImageSampler` portu + `BitmapImageSampler`. `PerceptualHashDuplicateCheck` ve `LaplacianBlurCheck` (sentetik `LumaMatrix` ile birim test). Yükleme öncesi özet diyaloğu (F9).
- [ ] **T4.4** Reaksiyonlar, `WeightedEngagementScorer` + `MostDownloadedScorer`, "En İyi 10" ekranı (F10).
- [ ] **T4.5** F6-lite: `UploadCommand` 2 dk gecikmeli, bildirimde iptal (T4.1'i yeniden kullanır).
- [ ] **T4.6** (Opsiyonel) `SpaceFactory` + `EventBuilder`.

### Faz 5 — Cila ve teslim (3–4 gün)

- [ ] **T5.1** (Zaman kalırsa) `SupabaseBackendFactory`. Aynı arayüzler ve aynı contract testleri. Rol kontrolü sunucuda RLS/policy ile de uygulanır (§10).
- [ ] **T5.2** Diyagram–kod tutarlılık taraması (matris + opsiyonel `check-uml-names.sh`)
- [ ] **T5.3** Tüm `.puml` dosyalarını SVG/PNG render et, rapora ekle
- [ ] **T5.4** Rapor: mimari, kalıp gerekçeleri, dil/DI ile karşılananlar, kullanılmayanlar, güvenlik/gizlilik, gelecek çalışma
- [ ] **T5.5** Sunum ve demo senaryosu

---

## 10. Güvenlik ve gizlilik (rapora girecek)

- **`AccessControlProxy` gerçek güvenlik değildir.** İstemci tarafında iyi bir Protection Proxy örneğidir. Supabase kullanılırsa rol kontrolü sunucuda RLS/policy ile de uygulanmalıdır. İstemcideki kontrol yalnızca UX ve tasarım örneğidir.
- **Katılım kodu (6 hane = 10⁶ olasılık):** kısa ömür, kullanım sınırı (tek/çok kullanımlık), yanlış deneme sınırı (rate limit), yönetici tarafından iptal edilebilirlik.
- **GPS'li EXIF'i korumak bilinçli bir karar ve gizlilik riskidir.** Orijinal dosya değişmediği için konum bilgisi dosyayla birlikte gruba dağılır. Rapora gerekçeli risk notu yaz. Yükleme öncesi "konum bilgisi dosyada kalır" uyarısı gösterilebilir.
- **Süreli silme:** `StoragePolicy` süresi dolan dosyalar sunucuda silinir. İndiren kullanıcının telefonundaki kopya silinmez; bu sınırı belgele.
- **Anonim misafir:** cihaz bazlı geçici kimlik. Etkinlik bitince geçersiz olur.

## 11. GitHub Actions workflow (`.github/workflows/android.yml`)

**Build sorumluluğu GitHub Actions'tadır:** Her push/PR'da testler çalışır ve debug APK üretilir. APK, Actions çalışmasının artifact'ından indirilir; yerel makinede Android Studio ile build almak zorunlu değildir.

```yaml
name: Android CI
on:
  push:
    branches: [main]
  pull_request:

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
      - uses: gradle/actions/setup-gradle@v4
      - run: chmod +x gradlew          # emniyet; asıl çözüm: izni repoya commit etmek (aşağıya bak)
      - run: ./gradlew test assembleDebug
      - uses: actions/upload-artifact@v4
        if: always()
        with:
          name: test-reports
          path: |
            domain/build/reports/tests/
            app/build/reports/tests/
      - uses: actions/upload-artifact@v4
        with:
          name: app-debug
          path: app/build/outputs/apk/debug/app-debug.apk
```

- `gradlew` çalıştırma iznini bir kez commit et: `git update-index --chmod=+x gradlew`. Windows'ta bu izin kaybolabilir.
- Action sürüm numaralarını (`@v4`) yazarken güncel sürümle değiştir.
- Release imzalama gerekmiyor, debug APK yeterli.

## 12. Çalışma kuralları (kod yazan ajan için)

1. Göreve başlamadan önce ilgili bölümü (§4–§7) oku; §7 kod şablonu değil, tasarım sınırıdır.
2. Kalıbı yalnızca §6'da belirtilen yerde uygula. Yeni kalıp ekleme, gereksiz soyutlama yazma. Tek implementasyonlu Strategy/Factory yazma.
3. `:domain` modülüne Android bağımlılığı ekleme. Piksel, dosya ve zaman işi için port tanımla, uygulamasını `:app/platform` içine koy.
4. §5'teki sorumluluk sınırlarına uy: retry yalnızca WorkManager'da, dosya silme yalnızca `StoragePolicy`'de, `EventState` içinde yan etki yok.
5. Her görev = kod + birim test + (sınıf ekleniyor/değişiyorsa) `.puml` ve izlenebilirlik matrisi güncellemesi.
6. Zamana bağlı her şey `Clock` üzerinden.
7. Küçük commit'ler. Mesaj biçimi: `feat(domain): add Album composite`.
8. Bir görev yol haritasıyla çelişiyorsa uygulamadan önce sor ve bu dosyayı güncelle.

## 13. Açık sorular

- Teslim tarihi ve ekip büyüklüğü → `[TARİH]` ve faz süreleri buna göre ayarlanacak.
- 2 günlük sprint hedefi onaylı mı? (Varsayılan: §9'daki AI destekli kesit; tam MVP değil.)
- MediaStore spike'ı için gerçek Android cihaz var mı, yoksa emülatör mü kullanılacak?
- Hoca belirli kalıpları zorunlu tutuyor mu? Tutuyorsa §6 buna göre güncellenir.
- Uygulama adı ve paket adı (şimdilik `ortakgaleri`, `com.example` geçici).
- Spike S1 sonucuna göre: Photo Picker mı, klasik `MediaStore` seçici mi kullanılacak?
- Rapor formatı/sayfa sınırı ve sunum süresi var mı?

## 14. İlk prompt önerileri

**2 günlük sprint, Gün 1:**
> `@docs/ROADMAP.md` dosyasını oku. §9'daki "2 günlük hızlı sprint" bölümünde Gün 1'i G1.1'den başlayarak görev görev uygula. Her görevin sonunda testleri/CI'ı çalıştır ve sonucu söyle. Yeşil değilse sonraki göreve geçme.

**2 günlük sprint, Gün 2:**
> `@docs/ROADMAP.md` dosyasını oku. Sprint'te Gün 2'yi G2.1'den başlayarak görev görev uygula. Diyagramlardaki sınıf adlarıyla kodun birebir uyduğunu her görev sonunda kontrol et.

**Uzun plan, Faz 2:**
> `@docs/ROADMAP.md` dosyasını oku. Faz 2'yi (T2.1–T2.5) uygula: `:domain` (kotlin jvm) + `:app` modülleri, §4'teki paket iskeleti, Hilt, `InMemoryBackendFactory` ve GitHub Actions workflow'u. Bitince §9'daki ortak "Bitti sayılır" kriterini tek tek kontrol et.
