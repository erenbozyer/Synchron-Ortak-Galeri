# Synchron Ortak Galeri — Kullanıcı Hikâyeleri

> **Durum:** T0.2 taslağı (Faz 0). Bu belge, `ortak-galeri-yol-haritasi.md` §2'deki **asgari teslim**
> çizgisini (F1–F5) kullanıcı gözünden tarif eder. Kalıp adları ve sınıf adları yol haritası §4/§6/§7
> ile aynıdır; ayrıntılar `docs/pattern-decisions.md` ve `docs/diagrams/*.puml` içindedir.
>
> **Dil kuralı:** Hikâyeler Türkçedir; kod, sınıf, test ve diyagram adları İngilizcedir.
> **Kapsam dışı (esnek faz):** F7 (swipe ile ayıklama), F9 (kopya/bulanık filtresi), F10 (emoji
> reaksiyon + "En İyi 10"), F6-lite (2 dk iptal penceresi), Supabase adaptörü bu hikâyelerde yoktur;
> yol haritasındaki sırayla, asgari çizgi bittikten sonra ele alınır.

## Rol tanımları

| Rol | Tanım | Kapsam |
|---|---|---|
| **Üye** | Bir klasöre davetle katılmış, kayıtlı kullanıcı. Klasör bazında rolü `Role.ADMIN`, `Role.UPLOADER` veya `Role.VIEWER` olabilir; "Üye" hikâyeleri tipik `UPLOADER`/`VIEWER` davranışını anlatır. | Klasör, alt albüm, medya (F1, F4, F5) |
| **Yönetici** | Klasörün/etkinliğin `Role.ADMIN` rolündeki üyesi; üye, davet kodu ve depolama modunu yönetir. | Klasör/etkinlik yönetimi (F1, F2, F3) |
| **Misafir** | Hesap açmadan 6 haneli katılım koduyla bir **etkinlik odasına** katılan anonim kullanıcı. Cihaz bazlı geçici kimliği yalnızca etkinlik geçerliyken (etkinlik bitene kadar) geçerlidir. | Etkinlik odası (F2, F4, F5) |

**Ortak varsayımlar**

- Zamanın tek kaynağı `Clock` portudur; cihaz saati değişse bile kararlar `Clock.now()` ile verilir.
- Durumun tek doğru kaynağı repository + `StateFlow`'dur; UI kendi başına durum tutmaz, mutasyona
  açık liste almaz.
- Yükleme idempotens anahtarı istemcinin ürettiği `media_id` (UUID) + SHA-256'dır. Retry **yalnızca**
  WorkManager backoff'undadır; yükleme decorator zincirinde retry yoktur.
- Silme kararının tek otoritesi `StoragePolicy.expiresAt(uploadedAt, space)`'tir (K-1 kararı).
- Öncelikler: **A** = asgari teslim (zorunlu), **E** = esnek faz (bu belgede yok).

---

## 1. Üye hikâyeleri

### US-U1 — Klasörlerimi ve alt albümleri tek ağaçta görmek

- **Rol:** Üye · **Öncelik:** A · **Özellik:** F1
- **Hikâye:** Bir üye olarak, üyesi olduğum klasörleri, alt albümleri ve içlerindeki medyayı tek bir
  hiyerarşide görmek istiyorum; böylece ağacın neresinde olduğumu ve her albümde kaç fotoğraf /
  ne kadar yer olduğunu anlayabilirim.
- **Kabul kriterleri:**
  - [ ] Uygulama açılışında üyesi olduğum klasörler listelenir; her satırda toplam medya sayısı ve
    toplam boyut görünür (`GalleryNode.mediaCount()`, `GalleryNode.totalSizeBytes()`).
  - [ ] Bir klasöre/alt albüme girince çocuk albümler ve medyalar görünür; iç içe en az 3 seviyede
    sayım ve boyut özyinelemeli olarak doğrudur.
  - [ ] Boş bir albüm "0 medya" gösterir; hata/çevrimdışı durumda Room önbelleğindeki son veri
    gösterilir ve hata kullanıcıya yumuşakça bildirilir.
  - [ ] UI yalnızca repository'nin `StateFlow`'undan gelen salt-okunur snapshot'ı kullanır; ekranda
    albüm ağacı mutasyona açık bir listeyle tutulmaz (`Album.withChild` yeni kopya döner).
  - [ ] `VIEWER` rolündeki üye "Albüm oluştur / Fotoğraf yükle" eylemlerini görmez.
- **Test / diyagram:** `AlbumTest` · `class-domain.puml` · Composite.

### US-U2 — Fotoğrafı orijinal kalitede yüklemek

- **Rol:** Üye (`UPLOADER`/`ADMIN`) · **Öncelik:** A · **Özellik:** F4 (ve F1, F5)
- **Hikâye:** Bir üye olarak, seçtiğim JPEG/HEIC fotoğrafı hiçbir kalite kaybı olmadan, EXIF'iyle
  birlikte yüklemek istiyorum; böylece gruptaki herkes orijinali benim gördüğüm gibi görsün ve
  yükleme geçici bir ağ hatasında kendiliğinden tamamlansın.
- **Kabul kriterleri:**
  - [ ] Fotoğraf Photo Picker veya MediaStore seçicisiyle seçilir (S1 spike kararına göre; bkz.
    `docs/spikes/mediastore.md`); JPEG ve HEIC ayrı ayrı çalışır.
  - [ ] Yükleme sırasında "yükleniyor" durumu görünür; yükleme tamamlanınca medya ilgili albümde
    listelenir.
  - [ ] Orijinal dosya **bayt bayt değişmez**: yükleme sonrası indirilen dosyanın SHA-256'sı
    kaynak dosyanın SHA-256'sına eşittir.
  - [ ] EXIF (varsa `DateTimeOriginal`, GPS enlem/boylam) yükleme anında okunur ve medya kaydına
    JSON metadata olarak yazılır; orijinal dosyadan EXIF silinmez/değiştirilmez.
  - [ ] Galeri listesi için ~50 KB altı thumbnail üretilir; thumbnail yükleme hattının bir adımıdır
    (`ThumbnailUploader`).
  - [ ] Aynı `media_id` + SHA-256 ile aynı yükleme iki kez çalışırsa backend'de tek kayıt oluşur
    (idempotent `upsert`); farklı bayt + aynı `media_id` çakışma hatası verir.
  - [ ] Geçici hata (ağ/zaman aşımı) otomatik yeniden denenir; retry **yalnızca** WorkManager
    backoff'undadır (`Result.retry()`, `runAttemptCount` üst sınırı), decorator zincirinde retry
    yoktur. Kalıcı hatada kullanıcıya anlaşılır hata ve "yeniden dene" seçeneği gösterilir.
  - [ ] Etkinlik odasında yükleme yalnızca `EventState.Active` iken kabul edilir; diğer
    durumlarda reddedilir ve neden gösterilir.
- **Test / diyagram:** `UploadPipelineTest`, `UploadMediaUseCaseTest` · `class-transfer.puml`,
  `seq-upload.puml` · Decorator, Strategy, Abstract Factory.

### US-U3 — Galeride hızlı gezinmek, orijinali isteyince görmek

- **Rol:** Üye (`VIEWER`/`UPLOADER`/`ADMIN`) · **Öncelik:** A · **Özellik:** F5
- **Hikâye:** Bir üye olarak, galeriyi açtığımda yalnızca hızlı yüklenen önizlemeleri görmek, bir
  fotoğrafı tam ekran açtığımda veya indirdiğimde ise orijinali istemek istiyorum; böylece veri ve
  pil harcamadan gezinebilirim.
- **Kabul kriterleri:**
  - [ ] Galeri listesi açılırken **hiçbir orijinal dosya indirilmez**; yalnızca thumbnail'lar
    kullanılır (Proxy'nin "virtual" davranışı).
  - [ ] Bir fotoğrafa dokununca orijinal istek üzerine indirilir; yükleme göstergesi görünür.
  - [ ] Aynı orijinal ikinci kez açıldığında önbellekten gelir; ikinci bir ağ indirmesi yapılmaz
    (Proxy'nin "caching" davranışı). Hatalı/yarım sonuç önbelleğe yazılmaz.
  - [ ] İndirme yetkisi rol ve etkinlik durumuna göre denetlenir: `VIEWER`/`UPLOADER`/`ADMIN`
    indirebilir; `EventState.Expired` odada indirme reddedilir, `Ended` odada (arşiv) serbesttir.
  - [ ] Yetkisiz istekte kullanıcıya "bu içeriğe erişemiyorsunuz" mesajı gösterilir; çökme olmaz.
  - [ ] İndirme sırasında yarım dosya kalırsa (`*.part`) hata/iptal durumunda temizlenir.
- **Test / diyagram:** `OriginalMediaProxyTest`, `AccessControlProxyTest` ·
  `class-transfer.puml`, `seq-preview-original.puml` · Proxy (virtual+caching, protection).

### US-U4 — Orijinali telefon galerisine kaydetmek

- **Rol:** Üye · **Öncelik:** A · **Özellik:** F5 (ve F4)
- **Hikâye:** Bir üye olarak, beğendiğim fotoğrafın orijinalini telefonumun galerisine kaydetmek
  istiyorum; böylece çevrimdışıyken de aynı kalitede, doğru tarih ve konum bilgisiyle
  görüntüleyebilirim.
- **Kabul kriterleri:**
  - [ ] "Galeriye kaydet" orijinal baytları MediaStore'a yazar; `DATE_TAKEN` orijinal çekim
    tarihinden gelir, dosya adı anlamlıdır (`OrtakGaleri` altında).
  - [ ] Kaydedilen dosyanın SHA-256'sı kaynak orijinalle aynıdır; GPS dahil EXIF korunur (S1
    karar kapısı; bkz. `docs/spikes/mediastore.md`).
  - [ ] MediaStore'a yazma bu cihazda mümkün değilse dosya uygulama klasörüne indirilir ve
    kullanıcıya nerede olduğu söylenir (Kesme Sırası #1).
  - [ ] Kaydetme sırasında `.part` dosyasına yazılıp başarıda yeniden adlandırılır; hata/iptalde
    `.part` silinir.
  - [ ] Kullanıcı, sunucudaki süreli kopya silinse bile telefonuna kaydettiği kopyanın
    silinmeyeceği konusunda bilgilendirilir (bkz. `docs/security-privacy.md`).
- **Test / diyagram:** `MediaStoreGalleryWriterTest` (cihaz testi), `OriginalMediaProxyTest` ·
  `seq-preview-original.puml` · Proxy + Adapter.

### US-U5 — Yeni fotoğrafları elle yenilemeden görmek

- **Rol:** Üye · **Öncelik:** A · **Özellik:** F1
- **Hikâye:** Bir üye olarak, grubun diğer üyeleri fotoğraf yüklediğinde galeri listemin ve "yeni
  medya" rozetimin kendiliğinden güncellenmesini istiyorum; böylece uygulamayı kapatıp açmam
  gerekmez.
- **Kabul kriterleri:**
  - [ ] Başka bir üye (veya testte ikinci "cihaz" abonesi) yükleme yaptığında galeri listesi
    yeniden yükleme olmadan güncellenir.
  - [ ] En az iki bağımsız abone tipi vardır: hedeflenen galeri listesi (`GalleryViewModel`) ve
    rozet sayacı (`BadgeViewModel`) Faz 3'te `Subject.asFlow()` adaptörüyle bağlanacaktır; mevcut
    kodda `FolderChannelTest` iki bağımsız lambda abone ile aynı davranışı doğrular.
  - [ ] Ekrandan çıkınca abonelik kapanır; sonraki olaylar o ekrana/aboneye iletilmez (sızıntı
    yok; `Subscription.unsubscribe()` ve hedeflenen `awaitClose` davranışı).
  - [ ] Çevrimdışıyken son veri Room önbelleğinden gösterilir; bağlantı gelince kaçırılan olaylar
    repository/realtime üzerinden yakalanır.
- **Test / diyagram:** `FolderChannelTest` · `class-domain.puml` ·
  Observer.

---

## 2. Yönetici hikâyeleri

> Yönetici, `Role.ADMIN` rolündeki üyedir ve tüm Üye hikâyelerine (US-U1…US-U5) ek olarak
> aşağıdakilere sahiptir.

### US-Y1 — Klasör oluşturmak ve depolama modunu seçmek

- **Rol:** Yönetici · **Öncelik:** A · **Özellik:** F1 (ve F3)
- **Hikâye:** Bir yönetici olarak, yeni bir klasör veya alt albüm oluştururken içeriğin süreli mi
  (72 saat sonra silinir) yoksa kalıcı arşiv mi olacağını seçmek istiyorum; böylece grubun
  beklentisi ile saklama davranışı baştan uyumlu olur.
- **Kabul kriterleri:**
  - [ ] Klasör oluşturma formunda ad ve depolama modu (`TemporaryPolicy` / `PermanentArchive`)
    seçilir; seçim yapılmadan oluşturulamaz.
  - [ ] Seçilen modun sonucu formda açıkça yazılır: süreli klasörde dosyalar yüklendikten 72 saat
    sonra, süreli etkinlikte etkinlik bitiminden 24 saat sonra silinir; kalıcı arşivde otomatik
    silme yoktur.
  - [ ] Oluşturan üye o klasörde `Role.ADMIN` olur; alt albüm üst klasörün modunu devralır ve
    ağaçta `Album.withChild` ile görünür.
  - [ ] Aynı seviyede aynı adlı klasör/albüm için kullanıcı uyarılır (veri kaybı/karışıklık yok).
  - [ ] Mod seçimi yalnızca oluşturma anında yapılır; sonradan sessizce değiştirilemez (yanlışlıkla
    kalıcı verinin silinmesi/erişiminin açılması engellenir). *(Tasarım varsayımı; değiştirilmesi
    gerekiyorsa açık bir onay ve denetim kaydı gerekir.)*
- **Test / diyagram:** `StoragePolicyTest`, `AlbumTest` · `class-transfer.puml` ·
  Strategy (depolama modu → `StoragePolicy` seçimi DI'da tek noktada olacak; bağlama henüz yok).

### US-Y2 — Üye davet etmek ve katılım kodunu yönetmek

- **Rol:** Yönetici · **Öncelik:** A · **Özellik:** F1 (güvenlik: §10)
- **Hikâye:** Bir yönetici olarak, klasörüme üye davet etmek için 6 haneli bir katılım kodu
  üretmek, paylaşmak, kullanımını sınırlamak ve gerekirse iptal etmek istiyorum; böylece bağlantı
  yanlış ellere geçse bile erişim sınırlı kalır.
- **Kabul kriterleri:**
  - [ ] Kod 6 haneli sayısal bir değerdir, güvenli rastgelelikle üretilir; ekranda gösterilir ve
    kopyalanabilir.
  - [ ] Yönetici geçerlilik süresi (TTL), en fazla kullanım sayısı (tek/çok kullanımlık) ve
    kullanıcı rolü (`UPLOADER`/`VIEWER`) seçebilir.
  - [ ] Kod yalnızca süresi dolmamış, iptal edilmemiş ve kullanım hakkı bitmemişse kabul edilir.
    Başarılı her katılım kullanım sayacını artırır.
  - [ ] Yanlış denemeler (cihaz ve kod bazında) sınırlanır; sınır aşılınca geçici kilit uygulanır.
  - [ ] Yönetici kodu her an iptal edebilir; iptalden sonra kodla katılım reddedilir.
  - [ ] Hata mesajları kodun var olup olmadığını ayırt etmez ("kod geçersiz veya süresi dolmuş");
    kod loglara ve analitiklere yazılmaz.
  - [ ] Katılım başarılı olunca yeni üye klasörün üye listesinde seçilen rolle görünür.
- **Test / diyagram:** — (katılım kodu akışı henüz kodda yok; Faz 3) · `usecase.puml` ·
  güvenlik notları `docs/security-privacy.md` §3.

### US-Y3 — Üye rollerini yönetmek

- **Rol:** Yönetici · **Öncelik:** A · **Özellik:** F1
- **Hikâye:** Bir yönetici olarak, klasördeki üyelerin rolünü (`ADMIN`, `UPLOADER`, `VIEWER`)
  belirlemek ve değiştirmek istiyorum; böylece herkes yalnızca yapması gerekeni yapabilsin.
- **Kabul kriterleri:**
  - [ ] Yönetici bir üyeyi `ADMIN`, `UPLOADER` veya `VIEWER` yapabilir; değişiklik diğer
    cihazlardaki oturumlara bir sonraki senkronizasyonda yansır.
  - [ ] `VIEWER` rolündeki üye fotoğraf yükleyemez ve silemez; `UPLOADER` yükleyebilir ve
    indirebilir ama silme/üye yönetimi yapamaz; `ADMIN` hepsini yapabilir.
  - [ ] UI, rolün izin vermediği eylemleri gizler; **ayrıca** `AccessControlProxy` aynı isteği
    reddeder (UI'a güvenilmez). Reddedilen istek kullanıcıya anlaşılır biçimde bildirilir.
  - [ ] Rol değiştirme yetkisi yalnızca `ADMIN`'dedir; `UPLOADER`/`VIEWER` rol değiştiremez.
  - [ ] `AccessControlProxy`'nin istemci tarafı bir tasarım örneği olduğu, gerçek güvenliğin
    sunucuda (Supabase kullanılırsa RLS/policy) sağlanması gerektiği geliştirici notlarında
    belirtilir.
- **Test / diyagram:** `AccessControlProxyTest` · `class-transfer.puml`,
  `seq-preview-original.puml` · Proxy (protection); `docs/security-privacy.md` §2.

### US-Y4 — Etkinlik odası başlatmak

- **Rol:** Yönetici · **Öncelik:** A · **Özellik:** F2
- **Hikâye:** Bir yönetici olarak, belirli bir başlangıç ve bitiş zamanı olan bir etkinlik odası
  başlatmak istiyorum; böylece grup etkinlik süresince fotoğraf paylaşır, süre bitince oda
  salt-okunur olur ve misafirler kodla katılabilir.
- **Kabul kriterleri:**
  - [ ] Etkinlik başlığı, başlangıç ve bitiş zamanı girilir; bitiş başlangıçtan sonra olmalıdır
    (değilse form doğrulama hatası verir).
  - [ ] Depolama modu seçilir; `EventSchedule.expiresAt` aynı politikadan türetilir:
    `TemporaryPolicy` için `end + 24 saat`, `PermanentArchive` için `null` (hiç silinmez).
  - [ ] Etkinlik oluşturulduğunda durum `Scheduled`'dır; `start` anında `Active`, `end` anında
    `Ended`, `expiresAt` dolunca (`null` değilse) `Expired` olur (bkz. `state-event.puml`).
  - [ ] Ekranda durum ve geri sayım görünür; cihaz kapalıyken süre dolduysa ilk açılışta doğru
    duruma geçilir (`ReconcileEventsUseCase` + `Clock`).
  - [ ] Etkinlik odası için 6 haneli katılım kodu üretilir (US-Y2 kuralları geçerlidir).
  - [ ] Etkinlik odası arşiv klasörlerinden ayrıdır; etkinlik dışındaki klasörlerin modu ve
    görünürlüğü değişmez.
- **Test / diyagram:** `EventStateTest`, `ReconcileEventsUseCaseTest` ·
  `class-domain.puml`, `state-event.puml` · State.

### US-Y5 — Süreli içeriğin temizlenmesini ve arşivin kalıcılığını bilmek

- **Rol:** Yönetici · **Öncelik:** A · **Özellik:** F3 (K-1)
- **Hikâye:** Bir yönetici olarak, süreli bir klasör/etkinlikteki dosyaların ne zaman silineceğini
  ve kalıcı arşivdeki dosyaların asla otomatik silinmeyeceğini bilmek istiyorum; böylece veri
  kaybı sürprizi yaşamam.
- **Kabul kriterleri:**
  - [ ] Süreli klasörde her dosya `uploadedAt + 72 saat` sonra, süreli etkinlikte etkinlik
    bitişinden `24 saat` sonra silinir; bu, `StoragePolicy.expiresAt(uploadedAt, space)` ile
    hesaplanır.
  - [ ] Kalıcı arşivde `expiresAt == null`'dır; dosyalar otomatik silinmez ve etkinlik hiç
    `Expired` olmaz, `Ended` (arşiv) durumunda kalır.
  - [ ] `Ended` odada yükleme kapalı, indirme açıktır; `Expired` odada ikisi de kapalıdır ve
    kullanıcıya "süresi doldu" mesajı gösterilir.
  - [ ] Silme işlemini yalnızca `ExpireSweeper` yapar; `EventState.Expired` yalnızca erişimi
    kapatır, **dosya silmez** (K-1).
  - [ ] Yönetici, kullanıcıların cihazlarına indirdiği/kaydettiği kopyaların sunucudaki
    silinmeyle silinmeyeceği konusunda bilgilendirilir; gerçek backend'de asıl silmenin sunucu
    tarafında (cron/lifecycle) yapıldığı geliştirici notunda belirtilir.
- **Test / diyagram:** `StoragePolicyTest`, `ExpireSweeperTest`,
  `ReconcileEventsUseCaseTest` · `state-event.puml`, `seq-event-end.puml` · Strategy, State,
  Observer; `docs/security-privacy.md` §5.

---

## 3. Misafir hikâyeleri

> Misafir yalnızca bir **etkinlik odası** bağlamında vardır; klasör listesine, arşivlere veya
> başka etkinliklere erişemez. Kimliği cihaz bazlıdır ve etkinlik bitince geçersiz olur.

### US-M1 — Hesap açmadan kodla etkinliğe katılmak

- **Rol:** Misafir · **Öncelik:** A · **Özellik:** F2 (güvenlik: §10)
- **Hikâye:** Bir etkinlik davetlisi olarak, uygulamaya kaydolmadan veya kişisel bilgilerimi
  vermeden, bana verilen 6 haneli kodla etkinlik odasına katılmak istiyorum; böylece sadece
  etkinlik süresince odadaki fotoğraflara erişebilirim.
- **Kabul kriterleri:**
  - [ ] Katılım ekranı yalnızca 6 haneli kodu ister; e-posta, telefon veya şifre istemez.
  - [ ] Geçerli kodla katılımda cihaz bazlı anonim bir kimlik oluşturulur
    (`AuthService.signInAsGuest`), `Member(isGuest = true)` olarak etkinlik odasına
    eklenir.
  - [ ] Süresi dolmuş, iptal edilmiş, kullanımı bitmiş veya yanlış kod reddedilir; hata mesajı
    kodun var olup olmadığını ayırt etmez.
  - [ ] Yanlış deneme sınırı (rate limit) uygulanır; art arda hatalı denemelerde cihaz geçici
    olarak kilitlenir.
  - [ ] Etkinlik bitince misafir kimliği geçersiz olur (yol haritası hedefi; oturum–etkinlik
    bağı ve `Ended` anında kimlik iptali henüz kodda yoktur, bkz. `docs/security-privacy.md` R7).
    `Expired` sonrası erişim kapalıdır; yeniden katılım yeni bir geçerli kod gerektirir.
  - [ ] Katılım sonrası ekranda etkinlik adı, durumu ve geri sayım görünür.
- **Test / diyagram:** — (katılım kodu akışı henüz kodda yok; Faz 3; anonim oturum altyapısı `BackendFactoryContractTest` ile doğrulanır) · `usecase.puml` ·
  Abstract Factory/Adapter; `docs/security-privacy.md` §3 ve §6.

### US-M2 — Etkinlik odasındaki fotoğrafları ve geri sayımı görmek

- **Rol:** Misafir · **Öncelik:** A · **Özellik:** F2, F5
- **Hikâye:** Bir misafir olarak, katıldığım etkinlik odasındaki fotoğrafların önizlemelerini
  görmek ve etkinliğin ne zaman biteceğini takip etmek istiyorum; böylece etkinlik boyunca
  olup biteni kaçırmam.
- **Kabul kriterleri:**
  - [ ] Oda yalnızca katıldığım etkinliğin fotoğraflarını gösterir; başka klasör/etkinlik
    içerikleri görünmez.
  - [ ] Liste thumbnail'larla hızlı açılır; orijinaller yalnızca istenince indirilir (US-U3).
  - [ ] Ekranda etkinlik durumu (`Scheduled`/`Active`/`Ended`/`Expired`) ve geri sayım görünür;
    yeni yüklenen fotoğraflar elle yenilemeden listeye düşer (Observer).
  - [ ] Etkinlik `Ended` olduğunda yükleme kapanır, `Expired` olduğunda indirme de kapanır
    (`EventState`); `Ended` arşivinde indirme açıktır. Misafir kimliğinin etkinlik bitince
    geçersizleşmesi hedeftir; oturum–etkinlik bağı henüz kodda yoktur (R7).
  - [ ] Çevrimdışıyken son görülen içerik/önbellek gösterilir; yeni içerik için bağlantı gerekir.
- **Test / diyagram:** `FolderChannelTest` · `class-domain.puml` ·
  Observer.

### US-M3 — Etkinlik sırasında fotoğraf yüklemek

- **Rol:** Misafir (`UPLOADER` misafir) · **Öncelik:** A · **Özellik:** F4 (ve F2)
- **Hikâye:** Bir misafir olarak, etkinlik sürerken telefonumdaki fotoğrafları orijinal kalitede
  etkinlik odasına yüklemek istiyorum; böylece arkadaşlarımla aynı anda paylaşabilirim.
- **Kabul kriterleri:**
  - [ ] Yükleme yalnızca etkinlik `Active` iken ve misafir üye `UPLOADER` rolündeyken mümkündür;
    `Scheduled`, `Ended`, `Expired` durumlarında veya `VIEWER` misafirde istek reddedilir.
  - [ ] Orijinal baytlar ve EXIF korunur (US-U2 kriterleri geçerlidir); yükleme hattı
    `Thumbnail(Exif(Checksum(Raw)))` sırasıyla çalışır.
  - [ ] Yükleme öncesi "bu fotoğrafın konum bilgisi (varsa) dosyada kalır ve etkinlik
    katılımcılarıyla paylaşılır" uyarısı gösterilir; kullanıcı devam etmeden önce bilgilendirilir
    (bilinçli gizlilik kararı; `docs/security-privacy.md` §4).
  - [ ] Geçici hata WorkManager ile yeniden denenir; aynı `media_id` + SHA-256 idempotenttir.
  - [ ] Yükleme başarılı olunca fotoğraf odadaki tüm katılımcıların listesinde görünür.
  - [ ] Misafir, oda dışındaki klasörlere albüm oluşturma/üye yönetme gibi işlemleri yapamaz.
- **Test / diyagram:** `UploadPipelineTest`, `UploadMediaUseCaseTest`, `EventStateTest` ·
  `seq-upload.puml`, `state-event.puml` · Decorator, State.

### US-M4 — Beğendiğim orijinali indirmek/kaydetmek

- **Rol:** Misafir · **Öncelik:** A · **Özellik:** F5 (ve F2)
- **Hikâye:** Bir misafir olarak, etkinlik odasındaki bir fotoğrafın orijinalini indirip
  telefonuma kaydetmek istiyorum; böylece etkinlik bittikten sonra da o fotoğrafa sahip olurum.
- **Kabul kriterleri:**
  - [ ] Misafir, etkinlik süresince (`Active`) ve `Ended` arşivinde odadaki orijinalleri
    indirebilir; `Expired` durumda erişim reddedilir (K-1). Misafir kimliğinin `Ended` anında
    geçersizleşmesi yol haritası hedefidir; oturum–etkinlik bağı henüz kodda yoktur (R7).
  - [ ] İndirme `AccessControlProxy` → `OriginalMediaProxy` üzerinden yapılır; rol kontrolü ve
    önbellek davranışı US-U3'teki gibidir.
  - [ ] Telefon galerisine kaydetme US-U4'teki gibidir: SHA-256 eşitliği ve çekim tarihi korunur.
  - [ ] Kullanıcıya, sunucudaki kopya etkinlik bitiminden 24 saat sonra silinse bile cihazına
    kaydettiği kopyanın silinmeyeceği bilgisi verilir.
  - [ ] Misafir, etkinlik `Expired` olduktan sonra odaya yeni istekle erişemez; cihazda kalan
    kopya kullanıcıya aittir.
- **Test / diyagram:** `OriginalMediaProxyTest`, `AccessControlProxyTest` ·
  `seq-preview-original.puml` · Proxy; `docs/security-privacy.md` §5.

---

## 4. İzlenebilirlik özeti

| Hikâye | Rol | Özellik | Ana kalıplar | Diyagram | Ana testler |
|---|---|---|---|---|---|
| US-U1 | Üye | F1 | Composite | `class-domain.puml` | `AlbumTest` |
| US-U2 | Üye | F4, F5 | Decorator, Strategy, Abstract Factory | `class-transfer.puml`, `seq-upload.puml` | `UploadPipelineTest`, `UploadMediaUseCaseTest` |
| US-U3 | Üye | F5 | Proxy (virtual+caching, protection) | `class-transfer.puml`, `seq-preview-original.puml` | `OriginalMediaProxyTest`, `AccessControlProxyTest` |
| US-U4 | Üye | F5 | Proxy, Adapter | `seq-preview-original.puml` | `MediaStoreGalleryWriterTest`, `OriginalMediaProxyTest` |
| US-U5 | Üye | F1 | Observer | `class-domain.puml` | `FolderChannelTest` |
| US-Y1 | Yönetici | F1, F3 | Composite, Strategy | `class-transfer.puml` | `StoragePolicyTest`, `AlbumTest` |
| US-Y2 | Yönetici | F1 | (güvenlik kuralı) | `usecase.puml` | — (Faz 3) |
| US-Y3 | Yönetici | F1 | Proxy (protection) | `class-transfer.puml`, `seq-preview-original.puml` | `AccessControlProxyTest` |
| US-Y4 | Yönetici | F2 | State | `class-domain.puml`, `state-event.puml` | `EventStateTest`, `ReconcileEventsUseCaseTest` |
| US-Y5 | Yönetici | F3 | Strategy, State, Observer | `state-event.puml`, `seq-event-end.puml` | `StoragePolicyTest`, `ExpireSweeperTest` |
| US-M1 | Misafir | F2 | Abstract Factory, Adapter | `usecase.puml` | — (Faz 3), `BackendFactoryContractTest` |
| US-M2 | Misafir | F2, F5 | Observer, State | `class-domain.puml` | `FolderChannelTest`, `EventStateTest` |
| US-M3 | Misafir | F4, F2 | Decorator, State | `seq-upload.puml`, `state-event.puml` | `UploadPipelineTest`, `EventStateTest` |
| US-M4 | Misafir | F5, F2 | Proxy (protection, caching) | `seq-preview-original.puml` | `OriginalMediaProxyTest`, `AccessControlProxyTest` |

**Kapsam notu:** Yalnızca asgari teslim (F1–F5) hikâyeleri yazılmıştır. Esnek faz özellikleri
(F7 swipe, F9 kopya/bulanık, F10 reaksiyon/"En İyi 10", F6-lite iptal penceresi) ve Supabase
adaptörü asgari çizgi doğrulanmadan bu belgeye eklenmez; eklenecekse aynı biçimde rol bazlı
hikâyeler ve kabul kriterleriyle yazılır.

> **Kod uyumu notu:** `Subject.asFlow()`, `GalleryViewModel`, `BadgeViewModel`, `JoinWithCodeUseCase`
> gibi UI/katılım sınıfları henüz kodda yoktur; yukarıdaki ilgili kabul kriterleri Faz 3 hedefidir.
> Anonim oturum altyapısı `AuthService.signInAsGuest` / `BackendSession` ile hazırdır. Yükleme
> sırasında etkinlik durumu denetimi `UploadMediaUseCase` içinde doğrudan yapılmaz; rol/durum
> kontrolünün `AccessControlProxy` zinciri üzerinden uygulanması gerekir (bkz.
> `docs/security-privacy.md` §2 ve `docs/pattern-decisions.md` §6).
