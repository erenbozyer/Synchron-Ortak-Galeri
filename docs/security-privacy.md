# Synchron Ortak Galeri — Güvenlik ve Gizlilik Taslağı

> **Durum:** Tasarım/güvenlik taslağı (Faz 1). Kodda karşılığı olan sınıflar ve henüz
> uygulanmamış kontroller açıkça ayrılmıştır. Yol haritası §10'daki maddelerin tamamı bu
> belgede gerekçeli olarak ele alınır.
>
> **Dil kuralı:** Açıklamalar Türkçedir; sınıf, port, dosya ve izin adları İngilizcedir.
> **Bağlantılı belgeler:** `docs/pattern-decisions.md` (Proxy/Abstract Factory/Command kararları),
> `docs/spikes/mediastore.md` (S1 — cihazda doğrulanmayı bekliyor),
> `docs/spikes/workmanager.md` (S2 — cihazda doğrulanmayı bekliyor).

## 1. Kapsam, varlıklar ve tehdit modeli

Korunacak varlıklar:

| Varlık | Nerede tutulur? | Temel risk |
|---|---|---|
| Orijinal fotoğraf baytları (JPEG/HEIC) | Backend `MediaStorage` (InMemory/LocalDisk; ileride Supabase) + `OriginalMediaProxy` yerel önbelleği | Yetkisiz erişim, silinmeme, bütünlük bozulması, cihazda kalıcı kopya |
| EXIF/GPS metadata | Orijinal dosyanın içinde (değiştirilmez) + `MediaItem.exif` / `MediaCacheEntity.exifJson` | Konum gizliliği ihlali, grup içinde istenmeyen paylaşım |
| Oturum/kimlik | `AuthService` (`BackendSession`); LocalDisk'te `session.txt`, InMemory'de bellek | Oturum çalınması, süresi dolmuş kimliğin kullanılması, misafir suistimali |
| Katılım kodu | `Event.inviteCode` alanı (üretim/doğrulama akışı henüz kodda yok) | Kısa kodun tahmin edilmesi, tekrar kullanım, sızıntı |
| Roller/üyelik | `Member.role` (`Role.ADMIN/UPLOADER/VIEWER`), `MemberRepository` portu | Yetki yükseltme, istemci tarafı kontrolün atlatılması |
| Komut/kuyruk ve idempotency kayıtları | Room (`CommandRecordEntity`, `UploadRecordEntity`, `MediaCacheEntity`) | Kayıt kaybı/çift yükleme, yerel veri sızıntısı |
| Dosya sistemi geçici dosyaları | `PartFileStore` (`*.part`) | Yarım/bozuk dosya, yol kaçışı (path traversal) |

Varsayılan tehdit modeli: cihazdaki uygulama dosyalarına erişebilen veya istemci kodunu
değiştirebilen bir saldırgan istemci tarafı kontrolleri atlatabilir. Bu nedenle **gerçek yetki
kontrolü ve kalıcı veri silme sunucu tarafında** uygulanmak zorundadır; istemci kontrolleri
UX ve savunma derinliğidir.

## 2. `AccessControlProxy` gerçek güvenlik değildir

Kodda rol denetimi iki parçadır:

- `domain/.../strategy/AccessControlPolicy.kt`: saf politika. `AccessAction` (`UPLOAD`,
  `DELETE`, `DOWNLOAD`, `MANAGE_MEMBERS`, `CREATE_EVENT`), rol matrisi ve `EventState`
  yetenekleriyle AND işlemi; ihlalde `AccessDeniedException`.
- `app/.../data/proxy/AccessControlProxy.kt`: `domain.port.MediaStorage` uygulayan Protection
  Proxy. `upload` → `UPLOAD`, `download` → `DOWNLOAD`, `delete` → `DELETE`;
  `exists` yalnızca varlık sorgusudur ve engellenmez. `withRole(...)` aynı delegate için yeni
  proxy üretir.

Rol matrisi (`AccessControlPolicy.canPerform`):

| Rol | UPLOAD | DOWNLOAD | DELETE | MANAGE_MEMBERS | CREATE_EVENT |
|---|---|---|---|---|---|
| `ADMIN` | ✓ | ✓ | ✓ | ✓ | ✓ |
| `UPLOADER` | ✓ | ✓ | ✗ | ✗ | ✗ |
| `VIEWER` | ✗ | ✓ | ✗ | ✗ | ✗ |

`EventState` verilmişse `canUpload`/`canDownload` sonucu durumla AND'lenir:
`Scheduled` ikisi de kapalı; `Active` ikisi de açık; `Ended` yükleme kapalı/indirme açık;
`Expired` ikisi de kapalı.

**Sınırlar ve mevcut boşluklar:**

- Bu kontrol **istemci tarafındadır**; uygulamayı değiştiren veya API'yi doğrudan çağıran biri
  atlayabilir. Gerçek güvenlik için Supabase kullanıldığında **RLS/policy** (ve gerekli
  edge function / storage policy) sunucuda uygulanmalıdır; aksi halde istemci proxy'si yalnızca
  iyi bir tasarım örneği ve UX korumasıdır.
- `AccessControlProxy` yalnızca `role` + `EventState?` bilir; **space üyeliğini** kendisi
  doğrulamaz. Üyelik kontrolü çağıran/DI katmanında sağlanmalıdır; aksi halde yanlış role sahip
  bir aktör proxy'yi doğru delegate ile kullanabilir.
- Proxy şu an `AppModule`/`BackendModule` içinde otomatik olarak DI zincirine bağlı değildir;
  `UploadMediaUseCase` doğrudan `MediaStorage` kullanır ve `EventState.canUpload()` çağırmaz.
  Bu, entegrasyon tamamlanana kadar bir savunma boşluğudur (bkz. `pattern-decisions.md` §6).
- `Member.role` yalnızca bir alandır; rol değiştirme ve üye yönetimi use case/UI'ı henüz
  yazılmamıştır. `MemberRepository` portu vardır; sunucu tarafı doğrulama yoktur.

## 3. Katılım kodu güvenliği

Tasarım hedefi (yol haritası §10): 6 haneli sayısal kod, kısa ömür, kullanım sınırı,
yanlış deneme sınırı ve yönetici tarafından iptal edilebilirlik.

- **Entropi:** 6 hane = 10⁶ olasılık. Çevrimiçi kaba kuvvet saldırısına karşı tek başına
  yetersizdir; bu yüzden kodun ömrü kısa tutulmalı, tek/az kullanımlık olmalı, yanlış denemeler
  cihaz + kod bazında hız sınırına tabi olmalı ve deneme sayısı aşıldığında geçici kilit
  uygulanmalıdır. Kod üretimi kriptografik güvenli rastgelelikle (`SecureRandom` vb.) yapılmalı,
  sıralı/tahmin edilebilir üreteç kullanılmamalıdır.
- **Kullanım ve iptal:** Kod kaydı TTL, kalan kullanım hakkı ve iptal durumu taşımalıdır.
  Başarılı her katılım hakkı azaltmalı; süresi dolmuş, iptal edilmiş veya hakkı bitmiş kod
  reddedilmelidir. İptal işlemi yalnızca `ADMIN` rolündeki üyeye açık olmalıdır.
- **Hata mesajları ve loglar:** "Kod yok", "süresi dolmuş", "iptal edilmiş" durumları
  kullanıcıya **ayırt edilemez** biçimde ("kod geçersiz veya süresi dolmuş") dönmelidir; aksi
  halde kodun varlığı sızdırılır. Kod değerleri loglara, crash raporlarına veya analitiklere
  yazılmamalıdır.
- **Mevcut kod durumu:** `Event.inviteCode: String?` alanı vardır; ancak kod üretme/doğrulama/
  iptal use case'i, `JoinWithCodeUseCase` benzeri bir sınıf, hız sınırı veya `JoinResult` tipi
  **henüz yoktur**. `usecase.puml` ve kullanıcı hikâyeleri bu akışı hedef olarak tarif eder;
  güvenlik kontrolleri bu özellik yazılırken zorunlu kabul kriteri olarak uygulanmalıdır.

## 4. GPS'li EXIF'i korumak bilinçli bir karar ve risk

Orijinal dosya **bayt bayt değiştirilmez** ilkesi gereği EXIF (dolayısıyla GPS konumu, çekim
tarihi, kamera modeli vb.) dosyanın içinde kalır ve yüklenen/indirilen kopyada korunur:

- `ChecksumUploader` yalnızca SHA-256 hesaplar; baytlara dokunmaz.
- `ExifExtractingUploader` `ExifReader` ile EXIF'i **okur** ve `MediaUploadResult.exif`
  alanına (Map<String,String>) ekler; orijinal dosyaya yazmaz/silmez. `ExifInterfaceReader`
  bu portun Android uygulamasıdır.
- `RawUploader` ise orijinal baytları olduğu gibi `MediaStorage.upload`'a verir.
- `OriginalMediaProxy` indirilen orijinali SHA-256 ile doğrular ve olduğu gibi önbelleğe yazar.
- `MediaStoreGalleryWriter` galeriye yazarken baytları dönüştürmeden yazar; EXIF ve GPS
  korunur.

**Risk:** Bir kullanıcı fotoğraf yüklediğinde konum bilgisi (varsa) grup içindeki tüm
katılımcılara ve orijinali indiren herkese dağılır. Bu, "orijinal kalite/kayıpsız dosya"
gereksinimi ile bilinçli bir dengedir; kullanıcı bunu bilmelidir.

**Azaltıcı kontroller:**

- Yükleme öncesi açık uyarı: "Bu fotoğrafın konum bilgisi (varsa) dosyada kalır ve etkinlik
  katılımcılarıyla paylaşılır." Kullanıcı devam etmeden önce bilgilendirilir; istenirse ürün
  kararıyla ayrı bir "konum bilgisini kaldır" seçeneği ileride eklenebilir (varsayılan
  davranışı değiştirmeden).
- `MediaItem.exif` / Room `MediaCacheEntity.exifJson` içinde GPS yalnızca gerekli sıralama/
  harita amaçlı tutulmalı; UI'da yalnızca yetkili kullanıcıya gösterilmeli, loglara basılmamalı.
- Android 10+ scoped storage'da `ACCESS_MEDIA_LOCATION` izni olmadan MediaStore okuması GPS'i
  redakte edebilir. `ExifInterfaceReader.readFromUri` API 29+ için
  `MediaStore.setRequireOriginal(uri)` dener; izin yoksa/başarısızsa düz URI'ye düşer.
  Bu davranış `docs/spikes/mediastore.md` S1'de cihazda doğrulanmayı beklemektedir.
- Manifest'te şu an `ACCESS_MEDIA_LOCATION` veya başka izin yoktur; izin gerektiğinde yalnızca
  gerekçesiyle eklenmeli ve kullanıcıya runtime izin akışı gösterilmelidir.

## 5. Süreli silme, K-1 ve cihaz kopyaları

Silme kararının tek otoritesi `StoragePolicy.expiresAt(uploadedAt, space)`'tir (K-1):

- `TemporaryPolicy`: `FolderSpace` → `uploadedAt + 72 saat`; `EventSpace` →
  `space.schedule.end + 24 saat` (`eventExpiresAt(end)`).
- `PermanentArchive`: `expiresAt = null` → otomatik silme yoktur; etkinlik hiç `Expired` olmaz,
  `Ended`'da kalır.
- `EventState.Expired` yalnızca **erişimi kapatır**; dosya silmez. `ExpireSweeper.sweep(space)`
  `expiresAt != null && now >= expiresAt` olan medya için `MediaStorage.delete(storageKey)`,
  varsa `delete(thumbnailKey)` ve `MediaRepository.delete(mediaId)` çağırır.
- `ReconcileEventsUseCase.reconcile()` açılışta/ön planda durumu `Clock` ile uzlaştırır ve
  `Expired` etkinlikte `ExpireSweeper.sweep` tetikler. Klasörler için periyodik sweep çağıran iş
  henüz bağlı değildir.

**Sınırlar:**

- **Cihaz kopyaları silinmez:** Kullanıcının "Galeriye kaydet" ile `MediaStore`'a yazdığı dosya
  ve `OriginalMediaProxy` yerel önbelleği, sunucudaki süreli kopya silindiğinde otomatik
  silinmez. Bu kopyalar kullanıcıya aittir; kullanıcı kendi galerisinden silebilir. UI'da bu
  sınır açıkça belirtilmelidir.
- **Sunucu otoritesi:** Gerçek backend'de (ör. Supabase Storage + cron/lifecycle) silmenin asıl
  sahibi sunucudur. İstemcideki `ExpireSweeper` en iyi çaba yardımcısıdır (offline/demo);
  istemci silmeyi çalıştırmazsa sunucu taraflı yaşam döngüsü garantisi yoksa veri kalır.
- **Yerel Room/önbellek:** `MediaCacheEntity` meta verisi, `MediaCacheDao.evictOriginal` /
  `evictThumbnail` çağrılmadıkça cihazda kalabilir; uygulama `allowBackup="true"` iken Android
  yedeği bu dosyaları dışarı taşıyabilir (bkz. §8).

## 6. Anonim misafir

- `AuthService.signInAsGuest(displayName, sessionTtl = 24h)` cihaz bazlı anonim bir
  `BackendSession` üretir: `userId = "guest-<UUID>"`, `anonymous = true`, `issuedAt`,
  `expiresAt`. `currentSession()` süresi dolmuş oturumu siler ve `null` döner.
- Domain tarafında `Member(isGuest = true)` ile temsil edilir; misafir yalnızca bir etkinlik
  odası bağlamında vardır; klasör/arşiv erişimi yoktur.
- `LocalDiskAuthService` oturumu `filesDir/backend/auth/session.txt` içinde düz metin olarak
  saklar; `InMemoryAuthService` yalnızca bellek kullanır. Oturum dosyası cihaz yedeğine
  girmemelidir.
- **Mevcut boşluklar:** Etkinlik bitince oturumun kimlik geçersizleştirmesi (event ↔ session
  bağı) kodda yoktur; `signInAsGuest` yalnızca genel TTL ile çalışır. Misafir katılımı
  (6 haneli kod doğrulama, cihaz başına tek kimlik, yeniden katılım için yeni kod) ve hız
  sınırı henüz uygulanmamıştır. `displayName` dışında PII istenmez; `displayName` de gerekirse
  takma ad olarak kullanılmalıdır.
- Suistimal (aynı cihazdan çok sayıda oturum/deneme) riskine karşı cihaz başına oturum sınırı
  ve deneme hız sınırı eklenmelidir.

## 7. Bütünlük, idempotency ve dosya güvenliği

- **İdempotent yükleme:** İstemci `IdGenerator` ile `mediaId` (UUID) üretir; `UploadMediaUseCase`
  yükleme öncesi `MediaRepository.save(pending, space.id)` çağırır. Aynı `mediaId` ile ikinci
  çalıştırma backend'de `upsert` olur, çift kayıt oluşmaz. `ChecksumUploader` orijinal baytların
  SHA-256'sını sonuca ekler; `UploadLedger` (`UploadRecordDao`) aynı `mediaId` farklı SHA-256 ile
  gelirse `UploadIdempotencyConflictException` fırlatır; aynı klasörde aynı SHA-256'yı tespit
  edebilir.
- **Bütünlük doğrulaması:** `OriginalMediaProxy` indirilen orijinalin SHA-256'sını beklenen hash
  ile karşılaştırır; uyuşmazlıkta `MediaIntegrityException` fırlatır ve bozuk önbellek kopyasını
  atar. `MediaStoreGalleryWriter` yazma sonrası geri okuyup SHA-256 ve boyut doğrular; hata
  durumunda `IS_PENDING` kaydını siler ve `GalleryIntegrityException` fırlatır.
- **Yarım dosya yönetimi:** `PartFileStore` hedefin yanında `<ad>.part` dosyasına yazar; başarıda
  `ATOMIC_MOVE`/rename ile hedefe taşır; hata/iptalde `abort` ile siler; açılışta
  `cleanupStale(olderThanEpochMs)` bayatları temizler. `PartFileStore.resolve` kök dışına çıkmayı
  (`..`) reddeder; `LocalDiskFiles` dosya adlarını `DiskCodec` (base64url) ile kodlar;
  `OriginalMediaProxy.safeName` yol ayırıcılarını temizler. `MediaStoreGalleryWriter` yazma
  sırasında `IS_PENDING=1 → bayt yaz → IS_PENDING=0` kullanır.
- **Şifreleme:** Yerel disk/LocalDisk ve Room şu an düz dosya/veritabanıdır; cihaz şifrelemesi
  Android dosya tabanlı şifrelemeye dayanır. Yüksek gizlilik gerekiyorsa Room/SQLCipher veya
  uygulama düzeyi şifreleme eklenmelidir (kapsam dışı/gelecek çalışma).
- **Eşzamanlılık:** `InMemoryMediaStorage`/`LocalDiskMediaStorage` mutex ile korunur;
  `BackendMediaStorageAdapter` domain'in senkron çağrılarını `runBlocking` ile backend'in suspend
  API'sine bağlar; ana thread'de çağrılmamalıdır (performans/ANR riski).

## 8. İzinler, yapılandırma ve veri minimizasyonu

- **Manifest:** Şu an yalnızca uygulama/activity tanımları vardır; `INTERNET`,
  `ACCESS_MEDIA_LOCATION`, depolama veya kamera izni yoktur. Photo Picker kullanılırsa geniş
  depolama izni gerekmez. `ACCESS_MEDIA_LOCATION` yalnızca orijinal EXIF/GPS okumak için
  gerekiyorsa runtime izin akışıyla istenmeli; izin verilmezse GPS redakte edilmiş okumayla
  devam edilmelidir (S1 spike kararı).
- **Yedekleme:** `AndroidManifest.xml` içinde `android:allowBackup="true"` ve `fullBackupContent`
  kuralı yoktur. `filesDir/backend` (oturum, medya, komut kayıtları) ve Room veritabanı cihaz
  yedeğine girebilir. Gizlilik için `allowBackup="false"` veya oturum/medya/komut dizinlerini
  dışlayan `dataExtractionRules` / `backup_rules` tanımlanması önerilir.
- **Ağ:** Supabase/uzak backend eklendiğinde yalnızca HTTPS/TLS, sertifika doğrulaması, token'ların
  Android Keystore/EncryptedSharedPreferences ile saklanması ve RLS/policy uygulanması gerekir.
  `LocalDiskBackendFactory` demo/offline ailedir; üretim güvenliği sağlamaz.
- **Veri minimizasyonu:** Misafirden e-posta/telefon/şifre istenmez; `displayName` dışında kimlik
  bilgisi toplanmaz. EXIF metadata yalnızca gerekli alanlar için işlenmeli; hata ayıklama
  loglarında fotoğraf yolu, EXIF/GPS veya katılım kodu yazılmamalıdır.

## 9. Artık riskler ve yapılacaklar

| # | Risk | Etki | Azaltma / durum |
|---|---|---|---|
| R1 | İstemci tarafı rol kontrolünün atlatılması | Yüksek | Sunucu tarafı RLS/policy + üyelik doğrulaması zorunlu; `AccessControlProxy` yalnızca UX. **Açık.** |
| R2 | `UploadMediaUseCase`'in `EventState.canUpload()` kontrolü yapmaması | Yüksek | Use case'e durum kontrolü ekle veya `AccessControlProxy`'yi storage zincirine bağla. **Açık.** |
| R3 | 6 haneli katılım kodunun tahmin edilmesi / tekrar kullanımı | Yüksek | TTL, kullanım sınırı, hız sınırı, iptal, ayırt edilemez hata, güvenli rastgelelik; akış henüz yok. **Açık.** |
| R4 | GPS/EXIF'in grupta dağılması | Orta/Yüksek | Yükleme öncesi uyarı; bilinçli ürün kararı; ileride "konumu kaldır" seçeneği. **Kabul edilen risk.** |
| R5 | Cihazdaki galeri/önbellek kopyalarının silinmemesi | Orta | Kullanıcıya bilgi; `evictOriginal`/`evictThumbnail`; cihaz yedeğini kısıtla. **Kabul edilen sınır.** |
| R6 | `allowBackup=true` ile oturum/medya verisinin yedeğe çıkması | Orta | `allowBackup=false` veya backup kuralları. **Açık.** |
| R7 | Anonim misafir oturumunun etkinlik sonunda geçersizleşmemesi | Orta | Event-session bağı + TTL; etkinlik `Ended/Expired` olunca oturumu iptal et. **Açık.** |
| R8 | Supabase yokken demo/LocalDisk'in üretim güvenliği sanılması | Orta | Belgelerde demo ailesi olduğu açık; üretimde sunucu yetkilendirmesi. **Dokümante.** |
| R9 | Cihazda düz metin oturum/medya dosyaları | Düşük/Orta | Android dosya şifrelemesi + yedek kısıtı; ileride Keystore/şifreleme. **Kabul edilen sınır.** |
| R10 | `MediaStoreGalleryWriter`/EXIF okuma cihaz davranışının doğrulanmamış olması | Orta | Spike S1 cihaz testleri; hata durumunda uygulama klasörüne düşme. **Bekliyor.** |

## 10. Kodda karşılığı olan referanslar

- Rol/eylem politikası: `domain/src/main/kotlin/com/example/ortakgaleri/domain/strategy/AccessControlPolicy.kt`
- Protection proxy: `app/src/main/java/com/example/ortakgaleri/data/proxy/AccessControlProxy.kt`
- Virtual + caching proxy: `app/src/main/java/com/example/ortakgaleri/data/proxy/OriginalMediaProxy.kt`
- Silme politikası: `domain/src/main/kotlin/com/example/ortakgaleri/domain/strategy/TemporaryPolicy.kt`,
  `PermanentArchive.kt`, `StoragePolicy.kt`; sweeper `domain/.../usecase/ExpireSweeper.kt`
- State geçişleri: `domain/src/main/kotlin/com/example/ortakgaleri/domain/state/EventState.kt`
- Anonim oturum: `app/src/main/java/com/example/ortakgaleri/data/backend/AuthService.kt`,
  `inmemory/InMemoryAuthService.kt`, `localdisk/LocalDiskAuthService.kt`
- EXIF ve galeriye yazma: `app/src/main/java/com/example/ortakgaleri/platform/ExifInterfaceReader.kt`,
  `MediaStoreGalleryWriter.kt`
- İdempotency/bütünlük: `domain/.../port/MediaUploader.kt`, `app/.../data/upload/*`,
  `app/src/main/java/com/example/ortakgaleri/data/local/UploadLedger.kt`, `PartFileStore.kt`
- İlgili diyagramlar: `docs/diagrams/class-transfer.puml`,
  `docs/diagrams/seq-preview-original.puml`, `docs/diagrams/state-event.puml`,
  `docs/diagrams/seq-event-end.puml`
