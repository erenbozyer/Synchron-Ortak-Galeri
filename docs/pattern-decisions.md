# Synchron Ortak Galeri — Tasarım Kalıbı Kararları ve İzlenebilirlik

> **Durum:** Faz 1 tasarım dokümanı; koddaki gerçek sınıf adlarıyla hizalanmıştır.
> **Kaynak:** `ortak-galeri-yol-haritasi.md` §6 (kalıp haritası), §7 (tasarım notları), §8 (diyagram planı).
> **Dil kuralı:** Açıklamalar Türkçedir; sınıf, arayüz, paket, test ve diyagram adları İngilizcedir.
>
> Bu belge her kalıp için **Problem → Kalıp → Neden bu kalıp → Alternatif ve neden reddedildi →
> Kalıp olmadan ne olurdu → Gerçek uygulama kanıtı** düzenini izler. İzlenebilirlik matrisi
> §8'deki tablonun doldurulmuş halidir; bir sınıf adı değişirse aynı değişiklikte bu belge ve
> ilgili `.puml` güncellenir.

## 1. Kapsam ve sınıf adı sözleşmesi

Asgari teslim çizgisinde **7 çekirdek kalıp** kodda ve testte kanıtlanır:
Composite, State, Strategy, Decorator, Proxy, Observer, Abstract Factory (+ Adapter).
Bunlara ek olarak arayüz uyumu için **Adapter** aynı çizgide kullanılır; Abstract Factory
ailesinin taşıyıcısıdır.

Kodun gerçek durumu (bu belge ve diyagramlar için bağlayıcıdır):

- `:domain` saf Kotlin/JVM'dir; `android.*` ve Hilt import'u içermez.
- Aileler: `InMemoryBackendFactory` (test) ve `LocalDiskBackendFactory` (demo). Supabase ailesi
  opsiyonel gelecek çalışmadır ve şu an kodda yoktur.
- Observer: `FolderChannel : Subject<FolderEvent>`; `Subject.asFlow()` UI adaptörü ve ViewModel'ler
  Faz 3'te eklenecektir (şu an `presentation` altında yalnızca `MainActivity` ve `FoldersScreen`
  placeholder'ı vardır).
- Yükleme hattı: `ThumbnailUploader(ExifExtractingUploader(ChecksumUploader(RawUploader(storage))))`.
  Ayrı `UploaderDecorator` taban sınıfı, `RetryUploader`, `ThumbnailGenerator` veya `OriginalCache`
  sınıfı yoktur; ilgili davranışlar doğrudan dekoratörlerde, `ThumbnailEncoder` portunda,
  `MediaCacheDao` + `PartFileStore` üzerinden yürütülür.
- `MediaUploader` portu `domain/port` içindedir; dekoratörler `:app/data/upload` içindedir.
- `Space` sealed arayüzdür (`FolderSpace` / `EventSpace`); `storageMode` alanı veya `StorageMode`
  enum'u yoktur. `StoragePolicy` seçimi DI'da yapılması hedeflenir (bağlama henüz yok); dosya silme kararı `StoragePolicy.expiresAt`
  çağrısına aittir (K-1).
- `OriginalMediaProxy` domain `MediaStorage` portunu **uygulamaz**; `MediaStorage`'ı saran somut
  proxy sınıfıdır. `AccessControlProxy` ise `MediaStorage`'ı uygular (protection proxy).
- Backend ailesinin `com.example.ortakgaleri.data.backend.MediaStorage` arayüzü, domain'in
  `com.example.ortakgaleri.domain.port.MediaStorage` portundan ayrıdır; ikisini
  `BackendMediaStorageAdapter` bağlar.

## 2. Çekirdek kalıplar

### 2.1 Composite — galeri ağacı

- **Yer:** `domain/src/main/kotlin/com/example/ortakgaleri/domain/model/GalleryNode.kt`,
  `Album.kt`, `MediaItem.kt`
- **Problem:** Klasör, alt albüm ve fotoğraf tek bir ağaçta yaşar. UI'ın her düğüm tipi için ayrı
  sayım/boyut mantığı yazması ve iç içe yapıda yanlış hesap yapması riski vardır.
- **Kalıp:** `GalleryNode` ortak arayüzü (`id`, `name`, `mediaCount()`, `totalSizeBytes()`);
  `Album` iç düğüm (çocuk listesi), `MediaItem` yaprak. `Album.withChild()` / `withChildren()`
  değiştirilemez yeni kopya döner; savunma amaçlı `toList()` kullanılır.
- **Neden bu kalıp:** Yeni bir düğüm tipi eklendiğinde (ör. sonraki fazda akıllı albüm) mevcut
  çağıranlar değişmeden aynı arayüzü kullanır; özyinelemeli sayım tek yerde kalır.
- **Alternatifler:** Düz `List<MediaItem>` + `folderId` (hiyerarşi kaybolur, alt albüm sayımı
  elle yapılır); `sealed class Node` ile `when` (her yeni tip tüm `when`'leri kırar).
- **Kalıp olmadan:** Her ekranda ayrı ağaç yürüme kodu, tutarsız boyut/sayım ve mutasyona açık
  liste paylaşımı oluşurdu.
- **Kanıt:** `AlbumTest` (iç içe sayım/boyut, immutability). Tasarımdaki tek doğru kaynak
  repository + `StateFlow`'dur; UI mutasyona açık liste tutmaz.

### 2.2 State — etkinlik yaşam döngüsü

- **Yer:** `domain/src/main/kotlin/com/example/ortakgaleri/domain/state/EventState.kt`
  (`EventState`, `Scheduled`, `Active`, `Ended`, `Expired`); orkestrasyon
  `domain/.../usecase/EventLifecycleService.kt`, `ReconcileEventsUseCase.kt`
- **Problem:** Etkinlik odasının yetenekleri zamana ve sözleşme penceresine göre değişir:
  başlamadan önce kimse yükleyemez/indiremez; `Active` iken ikisi de serbesttir; `Ended` iken
  yükleme kapalı, indirme açıktır; `Expired` iken ikisi de kapalıdır. Cihaz kapalıyken süre
  dolabileceği için geçişler doğrudan `Scheduled → Ended/Expired` de atlayabilmelidir.
- **Kalıp:** `EventState` soyut sınıfı `canUpload()`, `canDownload()`, `advance(now, schedule)`
  sunar; dört durum `object`'tir. `EventState.resolve(now, schedule)` kanonik durumu hesaplar.
  Durumlar **saftır**: `Clock` enjekte edilmez, `now` parametredir; kalıcılık, bildirim ve
  temizlik `EventLifecycleService.sync(event)` tarafından yapılır.
- **Neden bu kalıp:** Durum başına davranış tabloda tek bir yerde toplanır; `if (now >= end)`
  koşulları use case'lere dağılmaz. Geçişlerin birim testi cihaz/DB olmadan yapılır.
- **Alternatifler:** `enum EventState` + `when` blokları (her çağıran tüm durumları bilmek
  zorunda kalır, yeni durumda derleme hatası tüm noktalara yayılır); `Event` içinde bayraklar
  (`isEnded`, `isExpired`) (çelişkili durumlar ve yan etki karışması).
- **Kalıp olmadan:** `Expired` durumunun dosya sildiği veya her use case'in kendi tarih hesabını
  yaptığı bir dağınıklık oluşur; K-1 ihlal edilir.
- **Kanıt:** `EventStateTest` (tüm sınırlar ve doğrudan atlamalar),
  `EventLifecycleServiceTest`, `ReconcileEventsUseCaseTest`, `ExpireSweeperTest`.
  Ayrıntılı diyagram: `state-event.puml`.

### 2.3 Strategy — depolama politikası

- **Yer:** `domain/src/main/kotlin/com/example/ortakgaleri/domain/strategy/StoragePolicy.kt`,
  `TemporaryPolicy.kt`, `PermanentArchive.kt`
- **Problem:** İki depolama modu vardır: süreli (klasör: `uploadedAt + 72 saat`; etkinlik odası:
  `end + 24 saat`) ve kalıcı arşiv (`null`, asla silinmez). Silme kararının tek otoritesi
  `StoragePolicy.expiresAt(uploadedAt, space)` olmalıdır (K-1).
- **Kalıp:** `StoragePolicy` arayüzü `bucket`, `expiresAt(uploadedAt, space)` ve
  `eventExpiresAt(end)` sunar; `TemporaryPolicy` ve `PermanentArchive` beton stratejilerdir.
  `newEventSchedule(start, end)` uzantısı `EventSchedule.expiresAt`'i aynı politikadan türetir.
- **Neden bu kalıp:** Yeni bir depolama modu (ör. "30 gün arşiv") yalnızca yeni bir sınıf + DI
  bağlamasıdır; `UploadMediaUseCase` ve `ExpireSweeper` değişmez.
- **Alternatifler:** `if (space.mode == ...)` koşulları (silme kuralı birden çok yere sızar,
  K-1'in tek otoritesi kaybolur); `enum` üzerinde sabit TTL tablosu (yeni modda tüm çağıranlar
  değişir).
- **Kalıp olmadan:** Bir modun `ExpireSweeper`'da, diğerinin `UploadMediaUseCase`'te
  hesaplanması gibi tutarsız TTL'ler ve yanlışlıkla kalıcı veri silme riski doğar.
- **Kanıt:** `StoragePolicyTest`; `ExpireSweeperTest`; `UploadMediaUseCaseTest`.
  `TemporaryPolicy` klasör/etkinlik ayrımını `when (space)` ile yapar (`FolderSpace`,
  `EventSpace`). Diyagram: `class-transfer.puml`, `seq-event-end.puml`.

### 2.4 Decorator — yükleme hattı

- **Yer:** Port `domain/src/main/kotlin/com/example/ortakgaleri/domain/port/MediaUploader.kt`
  (`MediaUploader`, `UploadRequest`, `MediaUploadResult`); uygulama
  `app/src/main/java/com/example/ortakgaleri/data/upload/`
  (`RawUploader`, `ChecksumUploader`, `ExifExtractingUploader`, `ThumbnailUploader`,
  `UploadPipeline`, `ThumbnailEncoder`, `AndroidWebpThumbnailEncoder`, `Hashing`)
- **Problem:** Tek bir fotoğraf yüklemesinde bağımsız adımlar vardır: orijinali değiştirmeden
  yazma, SHA-256 hesaplama, EXIF okuma (sonuca ekleme), ~50 KB WebP thumbnail üretip ayrı anahtara
  yükleme. Adımlar kombinlenebilir olmalı ve hiçbiri orijinal baytları değiştirmemelidir.
- **Kalıp:** `MediaUploader` tek arayüz (Component); `RawUploader` çekirdek (ConcreteComponent);
  `ChecksumUploader`, `ExifExtractingUploader`, `ThumbnailUploader` ConcreteDecorator'lardır ve
  `inner: MediaUploader` taşır. `UploadPipeline.build(...)` zinciri
  `ThumbnailUploader(ExifExtractingUploader(ChecksumUploader(RawUploader(storage))))` sırasıyla
  kurar. `MediaUploadResult` immutable sonuçtur; dekoratörler `copy(...)` ile alan ekler.
- **Neden bu kalıp:** Her adım ayrı test edilir; thumbnail başarısızlığı orijinal yüklemeyi
  düşürmez (dekoratör başarısızsa orijinal sonucu döner). Zincir sırası DI'da tek yerdedir.
- **Alternatifler:** Tek büyük `UploadService` metodu (adımlar bağımsız test edilemez, bir
  adımın hatası tümünü düşürür); kalıtımla `ChecksumRawUploader`, `ExifChecksumRawUploader` gibi
  sınıf patlaması (kombinasyonlar çoğalır).
- **Kalıp olmadan:** Yükleme kodunda iç içe `if`'ler ve birbirine bağımlı yan etkiler; EXIF
  okumanın orijinali değiştirmesi veya thumbnail hatasının yüklemeyi iptal etmesi riski.
- **Retry sınırı:** Decorator zincirinde `RetryUploader` **yoktur ve yazılmaz**. Retry yalnızca
  WorkManager + `CommandWorker` (`Result.retry()`, `runAttemptCount`/`maxAttempts`) ile yapılır.
  `UploadPipeline` yalnızca 4 katmanı kurar.
- **Kanıt:** `UploadPipelineTest` (sıra, SHA-256, EXIF, thumbnail, hata izolasyonu),
  `UploadMediaUseCaseTest`. Diyagram: `class-transfer.puml`, `seq-upload.puml`.

### 2.5 Proxy — orijinal erişimi ve rol koruması

- **Yer:** `app/src/main/java/com/example/ortakgaleri/data/proxy/AccessControlProxy.kt`,
  `OriginalMediaProxy.kt`; politika `domain/.../strategy/AccessControlPolicy.kt`
  (`AccessAction`, `AccessDeniedException` eşlik eder)
- **Problem:** (a) Galeri listesi açılırken orijinal dosyalar indirilmemeli; orijinal yalnızca
  tam ekran/indirme isteğiyle gelmeli ve ikinci açılışta önbellekten dönmelidir. (b) Rol ve
  etkinlik durumuna göre erişim ayrı bir sorumluluktur; gerçek depolama sınıfına karışmamalıdır.
- **Kalıp:**
  - `AccessControlProxy` — **Protection Proxy**: domain `MediaStorage` portunu uygular;
    `Role` + `EventState?` + `AccessControlPolicy` ile `upload` (UPLOAD), `download` (DOWNLOAD),
    `delete` (DELETE) denetler; `exists` engellenmez. `withRole(...)` yeni proxy üretir.
  - `OriginalMediaProxy` — **Virtual + Caching Proxy**: `MediaStorage`'ı, `MediaCacheDao`'yu,
    `Clock`'ı sarar; `.part` yazımı için kendi içinde `PartFileStore` oluşturur. `thumbnail(media)` yalnızca thumbnail önbelleğini/uzak
    `thumbnailKey`'i kullanır; orijinali tetiklemez. `original(media)` önbellekte SHA-256 uyumlu
    kopya varsa onu döner; yoksa `storage.download(media.storageKey)` yapar, SHA-256 doğrular,
    `.part` dosyasına yazıp atomik `commit` ile önbelleğe koyar. Bozuk kopya `evictOriginal` ile
    atılır. `MediaIntegrityException` uyuşmazlıkta fırlatılır.
- **Neden bu kalıp:** Virtual proxy "istemeden indirme" davranışını garanti eder; caching proxy
  ağ trafiğini azaltır; protection proxy yetki kontrolünü depolama kodundan ayırır. İki farklı
  proxy türü aynı çizgide somut olarak kanıtlanır.
- **Alternatifler:** Çağıran her ekranda `if (isFullScreen) download else thumbnail` (davranış
  unutulur, tekrarlar); rol kontrolünü `RawUploader`/backend içine gömmek (gerçek depolama
  ailesi role bağımlı hale gelir, test edilemez).
- **Kalıp olmadan:** Galeri açılışında tüm orijinaller indirilir (veri/pil kaybı); yetkisiz
  istekler depolamaya ulaşır; yarım indirme hedef dosya adıyla kalır.
- **Güvenlik sınırı (§10):** `AccessControlProxy` istemci tarafı bir tasarım örneğidir, gerçek
  güvenlik değildir; sunucuda RLS/policy gerekir. Ayrıca `UploadMediaUseCase` dekoratör hattını
  çalıştırırken `EventState.canUpload()` çağırmaz; `AccessControlProxy`'nin storage zincirine
  bağlanması veya use case'te durum denetimi bir entegrasyon boşluğudur (bkz. §6).
- **Kanıt:** `AccessControlProxyTest`, `OriginalMediaProxyTest`, `PartFileStoreTest`,
  `AccessControlPolicyTest`. Diyagram: `class-transfer.puml`, `seq-preview-original.puml`.

### 2.6 Observer — klasör olayları

- **Yer:** `domain/src/main/kotlin/com/example/ortakgaleri/domain/observer/Observer.kt`
  (`Observer<T>`, `Subscription`, `Subject<T>`, `FolderEvent` + `MediaAdded`/`MediaRemoved`/
  `ReactionAdded`), `FolderChannel.kt`
- **Problem:** Yeni medya veya reaksiyon geldiğinde birden fazla UI parçası (galeri listesi,
  rozet sayacı) aynı olaydan bağımsız olarak haberdar olmalı; abone ekran kapanınca sızıntı
  bırakmadan ayrılmalıdır.
- **Kalıp:** GoF Observer: `Subject<T>` `subscribe(observer): Subscription` ve
  `notifyObservers(event)` sunar; `FolderChannel` `CopyOnWriteArrayList` ile thread-safe
  ConcreteSubject'tir. `Subscription.unsubscribe()` idempotenttir. `FolderEvent` sealed
  arayüzüdür; `MediaAdded`, `MediaRemoved`, `ReactionAdded` iç içe olaylardır ve `folderId`
  taşır.
- **Neden bu kalıp:** Yayıncı, abone sayısını ve tiplerini bilmez; testte iki bağımsız lambda
  abone (galeri listesi + rozet sayacı) aynı olayı alır. Domain saf kalır; UI adaptasyonu
  `:app` katmanına aittir.
- **Alternatifler:** Repository'yi doğrudan dinlemek (domain olayları UI'a bağımlı hale gelir);
  global event bus (gizli bağımlılıklar, test edilemez yaşam döngüsü); her ekranın polling
  yapması (pil/gecikme).
- **Kalıp olmadan:** Yeni medya yüklendiğinde rozet/liste farklı yerlerden elle tetiklenir;
  ekran kapanınca abone kalır (sızıntı).
- **UI adaptörü:** Roadmap'teki `Subject.asFlow()` (`callbackFlow` + `awaitClose`) ve
  `GalleryViewModel`/`BadgeViewModel` **henüz kodda yoktur**; `presentation` altında yalnızca
  `MainActivity` ve `FoldersScreen` placeholder'ı bulunur. Repository'nin `StateFlow`'u tek
  doğru kaynaktır; `FolderChannel` ek olay kanalıdır. Bu boşluk §6'da raporlanmıştır.
- **Kanıt:** `FolderChannelTest`. Diyagram: `class-domain.puml`.

### 2.7 Abstract Factory (+ Adapter) — backend aileleri

- **Yer:** `app/src/main/java/com/example/ortakgaleri/data/backend/`
  (`BackendFactory.kt`, `AuthService.kt`, `MediaStorage.kt`, `RealtimeChannel.kt`,
  `RemoteDataSource.kt`, `inmemory/InMemoryBackendFactory.kt`, `localdisk/LocalDiskBackendFactory.kt`)
- **Problem:** Dört servis (`AuthService`, `MediaStorage`, `RealtimeChannel`, `RemoteDataSource`)
  birbirine tutarlı bir aile olarak ait olmalıdır; testte bellek içi, demoda disk üzerinde
  çalışan aile değiştirilebilmeli, iki aile aynı sözleşmeyi geçmelidir.
- **Kalıp:** `BackendFactory` Abstract Factory'si `auth()`, `storage()`, `realtime()`, `remote()`
  üretir. `InMemoryBackendFactory` ve `LocalDiskBackendFactory` ConcreteFactory'lerdir;
  servis sınıfları ConcreteProduct'lardır. Seçim yalnızca `BackendModule` içindedir (varsayılan
  `LocalDiskBackendFactory`). `BackendMediaStorageAdapter` (Adapter), backend'in suspend
  `MediaStorage` arayüzünü domain'in senkron `MediaStorage` portuna bağlar; platform adaptörleri
  (`ExifInterfaceReader → ExifReader`, `BitmapImageSampler → ImageSampler`,
  `AndroidWebpThumbnailEncoder → ThumbnailEncoder`, `WorkManagerScheduler → CommandScheduler`)
  Android API'lerini portlara çevirir.
- **Neden bu kalıp:** Aynı aileden olmayan servisleri karıştırmak derleme zamanında zorlaşır;
  aile değişimi tek DI bağlamasıdır. Contract testleri ortak sözleşmeyi iki gerçek aileye
  uygular: `MediaStorageContractTest` → `InMemoryMediaStorageContractTest` +
  `LocalDiskMediaStorageContractTest`; `BackendFactoryContractTest` →
  `InMemoryBackendFamilyContractTest` + `LocalDiskBackendFamilyContractTest`.
- **Alternatifler:** Her servis için ayrı `if (useLocal)` seçimi (tutarsız aile riski, DI'dan
  kaçış); yalnızca fake ile test (gerçek disk kalıcılığı/`.part` davranışı kanıtlanmaz).
- **Kalıp olmadan:** Testte bir servis in-memory, diğeri disk olabilir; yeni bir aile
  eklendiğinde sözleşme ihlalleri geç fark edilir.
- **Kanıt:** `MediaStorageContractTest`, `BackendFactoryContractTest`,
  `InMemoryMediaStorageContractTest`, `LocalDiskMediaStorageContractTest`,
  `InMemoryBackendFamilyContractTest`, `LocalDiskBackendFamilyContractTest`,
  `LocalDiskPersistenceTest`, `BackendMediaStorageAdapterTest`, `BackendModuleTest`.
  Diyagram: `class-infra.puml`. Supabase ailesi opsiyonel gelecek çalışmadır; aynı sözleşmeden
  geçmek zorundadır.

## 3. Esnek faz kalıpları (asgari çizgi dışında)

> Bu bölümdeki kalıplar asgari teslim çizgisini etkilemez; kodda yalnızca altyapı/arayüz
> düzeyinde bulunurlar. Eksik somut sınıflar §6'da listelenmiştir.

### 3.1 Command (F7 swipe / F6-lite iptal penceresi)

- **Yer:** `domain/.../command/Command.kt`, `CommandRecord.kt`, `CommandStore.kt`,
  `CommandFactory.kt`, `CommandQueue.kt`; `domain/.../port/CommandScheduler.kt`;
  `app/.../data/local/RoomCommandStore.kt` (+ `CommandDao`, `CommandRecordEntity`);
  `app/.../platform/CommandWorker.kt` (`CommandExecutor`, `StoreCommandExecutor`, `CommandWorker`,
  `CommandWorkerBridge`), `WorkManagerScheduler.kt`.
- **Problem:** Uzun süren indirme/yükleme işlemleri süreç ölümünden sonra kaybolmamalı,
  iptal edilebilmeli ve yarım `.part` dosyası temizlenmelidir. Aynı iş için WorkManager dışında
  ikinci bir retry mekanizması olmamalıdır.
- **Kalıp:** `Command` (`id`, `execute()`, `cancel()`); `CommandRecord` kalıcı kayıt;
  `CommandStore` (Room) kaydı saklar; `CommandFactory` kayıttan komutu yeniden üretir;
  `CommandQueue` kaydetmeden sonra `CommandScheduler.schedule` çağırır; `WorkManagerScheduler`
  `CommandWorker`'ı unique work olarak kuyruğa alır; `CommandWorker` `Result.retry()` +
  `runAttemptCount` sınırını uygular; iptalde `CommandExecutor.cancel` çağrılır.
- **Durum:** Altyapı ve testler (`CommandQueueTest`, `RoomCommandStoreTest`) vardır. Somut
  `DownloadCommand` / `UploadCommand` sınıfları ve bunların `UploadMediaUseCase`/indirme akışına
  bağlanması henüz kodda yoktur.
- **Diyagram:** `class-transfer.puml` (esnek faz paketi).

### 3.2 Strategy (ikinci kullanım): QualityCheck / EngagementScorer

- **Yer:** `domain/.../strategy/QualityCheck.kt` (`QualityCheck`, `QualityCheckResult`),
  `EngagementScorer.kt` (`EngagementScorer`, `EngagementMetrics`),
  `domain/.../port/ImageSampler.kt`, `app/.../platform/BitmapImageSampler.kt`,
  `domain/.../model/LumaMatrix.kt`.
- **Durum:** Arayüzler ve saf `LumaMatrix` / `BitmapImageSampler` vardır; `QualityCheck` ve
  `EngagementScorer` implementasyonları (pHash, Laplacian, ağırlıklı skorlayıcılar) ve testleri
  esnek fazda eklenecektir. Şu an tek implementasyonlu Strategy yazılmamıştır.
- **Kanıt:** `LumaMatrixTest`, `PlatformHelpersTest` (luma dönüşümü).

### 3.3 Factory Method + Builder: Space / EventSchedule

- **Yer:** `domain/.../model/Space.kt` (`Space`, `FolderSpace`, `EventSpace`),
  `EventSchedule.kt`; `StoragePolicy.newEventSchedule(start, end)` uzantısı.
- **Durum:** `FolderSpace`/`EventSpace` ve `EventSchedule` doğrulaması (`end > start`,
  `expiresAt >= end`) vardır. Ayrı `SpaceFactory`/`EventBuilder` sınıfları yoktur; Kotlin
  constructor + named argument yeterli görülmüştür. Gelecekte 7'den fazla opsiyonel alan
  gerekirse Factory Method/Builder değerlendirilecektir.

## 4. Dil / DI ile karşılananlar (kalıp sayılmaz)

- **Singleton:** Hilt `@Singleton` kapsamı GoF Singleton değildir; `BackendFactory`,
  `Clock`, `IdGenerator`, `ExifReader`, `ThumbnailEncoder`, `OrtakGaleriDatabase` DI ile tek
  örnek olur. `AppModule`, `BackendModule`, `RoomModule` bağlamaları yalnızca `:app/di`'dedir.
- **Flyweight:** Kotlin `enum` (`Role`) ve `object` (`EventState` durumları, `Hashing`,
  `UploadPipeline`, `CommandWorkerBridge`) paylaşımı sağlar; elle fabrika yazılmaz.
- **Facade:** `UploadMediaUseCase.execute(...)` yükleme hattının facade'ı gibi davranır; ayrı
  `TransferFacade` sınıfı yoktur.

## 5. Bilerek kullanılmayanlar

| Kalıp | Neden kullanılmadı? |
|---|---|
| **Prototype** | Kopyalanacak ağır/konfigüre nesne yok; `Album.withChild` ve `data class copy` ihtiyacı zaten immutable değer semantiğiyle karşılıyor. |
| **Bridge** | Bağımsız iki hiyerarşinin (soyutlama + uygulama) çapraz büyümesi yok; port/adapter ayrımı ve DI yeterli. |
| **Visitor** | Galeri ağacında yeni işlem eklendikçe düğüm tipi eklenmiyor; `mediaCount/totalSizeBytes` Composite içinde kalıyor. |
| **Memento** | Undo/geri alma gereksinimi yok; kalıcılık Room ve repository'nin sorumluluğu. |

## 6. Bilinen sapmalar ve entegrasyon boşlukları

Bu maddeler diyagramlarla kod arasında bilinçli olarak gizlenmemiş, açıkça not edilmiştir:

1. **UI/Observer adaptörü yok:** `Subject.asFlow()`, `GalleryViewModel`, `BadgeViewModel`,
   `UploadViewModel`, `GalleryScreen`, `PreviewScreen` henüz kodda yoktur; `presentation`
   yalnızca `MainActivity` ve `FoldersScreen` placeholder'ından oluşur. `FolderChannel`'ın
   UI'a akışı Faz 3'te bağlanacaktır.
2. **EventState yükleme denetimi:** `UploadMediaUseCase.execute(...)` içinde
   `EventState.canUpload()` çağrısı yoktur; rol/durum denetimi ancak `AccessControlProxy`
   storage'ı sararsa uygulanır. `AccessControlProxy` üretimi `AppModule`/`BackendModule`'e
   henüz bağlanmamıştır.
3. **Realtime entegrasyonu:** `UploadMediaUseCase` `RealtimeChannel.publish` çağırmaz; yalnızca
   opsiyonel `Subject<FolderEvent>` kanalına `notifyObservers` yapar. Backend `RealtimeChannel`
   servis ailesi ayrı olarak vardır.
4. **Retry bağlantısı:** `CommandQueue` + `CommandScheduler` + `WorkManagerScheduler` +
   `CommandWorker` altyapısı vardır; somut `UploadCommand`/`DownloadCommand` ve yüklemeyi bu
   kuyruğa bağlayan kod yoktur. Decorator zincirinde retry olmaması kuralı korunmuştur.
5. **Periyodik temizlik:** `ExpireSweeper.sweep(space)` / `sweepAll(spaces)` vardır; uygulama
   açılışında `ReconcileEventsUseCase.reconcile()` yalnızca `Event` durumunu uzlaştırır ve
   `Expired` olan etkinlik odalarında `sweep` çağırır. Klasörler için periyodik sweep çağıran iş
   bağlı değildir.
6. **EventNotifier uygulaması:** `EventNotifier` portu `domain/port` içindedir; `:app/platform`
   Android bildirim uygulaması henüz yazılmamıştır.
7. **Backend ayrı `MediaStorage`:** Roadmap §4'te `MediaStorage` domain portu olarak listelenir;
   backend paketinde ayrı bir `data.backend.MediaStorage` (suspend, `MediaKey`) vardır ve
   `BackendMediaStorageAdapter` ile bağlanır. Domain'de `MediaStorage` portu senkron, düz
   anahtarlıdır.
8. **MediaStoreGalleryWriter portu:** `MediaStoreGalleryWriter` ayrı bir `GalleryWriter` portu
   uygulamaz; doğrudan çağrılan platform adaptörüdür. Cihaz testi
   (`MediaStoreGalleryWriterTest`) henüz gerçek cihazda doğrulanmamıştır (spike S1 beklemede).
9. **Supabase:** Opsiyonel üçüncü aile henüz yoktur; eklendiğinde `BackendFactory` +
   `MediaStorageContractTest` + `BackendFactoryContractTest` sözleşmesini geçmelidir.
10. **StoragePolicy DI bağlaması:** `StoragePolicy` (`TemporaryPolicy`/`PermanentArchive`) ve
    depolama modu seçimi `AppModule`/`BackendModule` içinde henüz sağlanmaz; `UploadMediaUseCase`
    ve `ExpireSweeper` politikayı parametre olarak alır. Klasör/etkinlik oluşturup modu seçen
    use case de henüz yoktur.

## 7. İzlenebilirlik matrisi

| Kalıp | Sınıf / dosya | Birim / sözleşme testi | Diyagram | Özellik |
|---|---|---|---|---|
| Composite | `domain/.../model/GalleryNode.kt`, `Album.kt`, `MediaItem.kt` | `AlbumTest` | `class-domain.puml` | F1 |
| State | `domain/.../state/EventState.kt` (`Scheduled`, `Active`, `Ended`, `Expired`) | `EventStateTest` | `class-domain.puml`, `state-event.puml` | F2 |
| State (orkestrasyon) | `domain/.../usecase/EventLifecycleService.kt`, `ReconcileEventsUseCase.kt` | `EventLifecycleServiceTest`, `ReconcileEventsUseCaseTest` | `seq-event-end.puml`, `state-event.puml` | F2 |
| Strategy | `domain/.../strategy/StoragePolicy.kt`, `TemporaryPolicy.kt`, `PermanentArchive.kt` | `StoragePolicyTest` | `class-transfer.puml`, `state-event.puml` | F3 |
| Strategy + K-1 sweeper | `domain/.../usecase/ExpireSweeper.kt` | `ExpireSweeperTest` | `seq-event-end.puml`, `state-event.puml` | F3 |
| Decorator | `domain/.../port/MediaUploader.kt`; `app/.../data/upload/RawUploader.kt`, `ChecksumUploader.kt`, `ExifExtractingUploader.kt`, `ThumbnailUploader.kt`, `UploadPipeline.kt` | `UploadPipelineTest` | `class-transfer.puml`, `seq-upload.puml` | F4, F5 |
| Decorator (thumbnail) | `app/.../data/upload/ThumbnailEncoder.kt`, `AndroidWebpThumbnailEncoder.kt` | `UploadPipelineTest`, `PlatformHelpersTest` | `class-transfer.puml`, `seq-upload.puml` | F5 |
| Proxy (Protection) | `app/.../data/proxy/AccessControlProxy.kt`; `domain/.../strategy/AccessControlPolicy.kt` | `AccessControlProxyTest`, `AccessControlPolicyTest` | `class-transfer.puml`, `seq-preview-original.puml` | F1, F5 |
| Proxy (Virtual + Caching) | `app/.../data/proxy/OriginalMediaProxy.kt`; `app/.../data/local/MediaCacheDao`, `PartFileStore.kt` | `OriginalMediaProxyTest`, `PartFileStoreTest` | `class-transfer.puml`, `seq-preview-original.puml` | F5 |
| Observer | `domain/.../observer/Observer.kt`, `FolderChannel.kt` | `FolderChannelTest` | `class-domain.puml` | F1 |
| Abstract Factory | `app/.../data/backend/BackendFactory.kt`, `inmemory/InMemoryBackendFactory.kt`, `localdisk/LocalDiskBackendFactory.kt` | `BackendFactoryContractTest` → `InMemoryBackendFamilyContractTest`, `LocalDiskBackendFamilyContractTest` | `class-infra.puml` | altyapı |
| Abstract Factory (ürünler) | `app/.../data/backend/AuthService.kt`, `MediaStorage.kt`, `RealtimeChannel.kt`, `RemoteDataSource.kt` + `inmemory/*`, `localdisk/*` | `MediaStorageContractTest` → `InMemoryMediaStorageContractTest`, `LocalDiskMediaStorageContractTest`; `LocalDiskPersistenceTest` | `class-infra.puml` | altyapı |
| Adapter | `app/.../data/upload/BackendMediaStorageAdapter.kt`; `app/.../platform/ExifInterfaceReader.kt`, `BitmapImageSampler.kt`, `WorkManagerScheduler.kt` | `BackendMediaStorageAdapterTest`, `BackendModuleTest`, `PlatformHelpersTest` | `class-infra.puml` | altyapı |
| Adapter (MediaStore) | `app/.../platform/MediaStoreGalleryWriter.kt` | `MediaStoreGalleryWriterTest` (cihaz doğrulaması bekliyor) | `seq-preview-original.puml` | F5 |
| Observer / Repository (planlanan) | `domain/.../repository/GalleryRepository.kt`, `MediaRepository.kt`; `Subject.asFlow()` (henüz kodda yok) | — (Faz 3) | `class-domain.puml`, `seq-upload.puml` | F1 |
| Command (esnek) | `domain/.../command/Command.kt`, `CommandRecord.kt`, `CommandStore.kt`, `CommandFactory.kt`, `CommandQueue.kt`; `app/.../data/local/RoomCommandStore.kt`; `app/.../platform/CommandWorker.kt`, `WorkManagerScheduler.kt` | `CommandQueueTest`, `RoomCommandStoreTest` | `class-transfer.puml` | F7, F6-lite |
| Strategy ikinci (esnek) | `domain/.../strategy/QualityCheck.kt`, `EngagementScorer.kt` | — (uygulama yok, esnek faz) | — | F9, F10 |
| Yükleme facade | `domain/.../usecase/UploadMediaUseCase.kt` | `UploadMediaUseCaseTest` | `seq-upload.puml` | F4, F5 |
| Idempotency defteri | `app/.../data/local/UploadLedger.kt` | `UploadLedgerTest` | `seq-upload.puml` (not) | F4 |

> **Not:** `Owner`/`User` gibi ek roller `Member` + `Role` (`ADMIN`, `UPLOADER`, `VIEWER`)
> üzerinden modellenir; misafir `Member.isGuest = true` ve `AuthService`'in anonim oturumudur.
> `EventStateChanged` olayı, `OriginalCache`, `ThumbnailGenerator`, `UploaderDecorator` ve
> `GalleryWriter` gibi önceki taslak adlar kodda bulunmadığı için diyagramlardan çıkarılmıştır.
