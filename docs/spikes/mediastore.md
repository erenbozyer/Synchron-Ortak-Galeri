# Spike S1 — MediaStore / EXIF (T1b.1)

> **Durum: BEKLEMEDE — cihaz doğrulaması yapılmadı.**
> Bu belge bir *plan + hipotez + deney protokolü* kaydıdır. Bu makinede Android cihaz/emülatör ve
> `adb` bulunmadığı için aşağıdaki deneylerin hiçbiri çalıştırılmadı; hiçbir bulgu "doğrulandı"
> olarak işaretlenmedi. (JDK 17 ve Android SDK yalnızca derleme/JVM birim testleri için
> `/tmp/opencode/toolchain` altındadır; cihaz davranışını kanıtlamaz.) Kod tarafındaki spike
> malzemesi `spikes/s1-mediastore/` altındadır; adaptörler (`MediaStoreGalleryWriter`,
> `ExifInterfaceReader`) cihazda doğrulanmayı bekler.

İlgili yol haritası maddeleri: **G1.3**, **T1b.1**, **T3C.5** (F4/F5).
İlgili kararlar: minSdk 29 (scoped storage tek model), `MediaStore`'a `DATE_TAKEN` + orijinal baytlar
yazma, orijinal dosya **bayt bayt değişmez** (§5), GPS'li EXIF'i korumak bilinçli gizlilik riski (§10).

---

## 1. Amaç ve sorular

1. **(a) Okuma yolu:** Bir fotoğrafın orijinal baytlarına ve tam EXIF'ine (özellikle
   `GPSLatitude`/`GPSLongitude` ve `DateTimeOriginal`) iki seçim yolundan hangisiyle güvenilir
   ulaşılır?
   - **Yol A — Klasik MediaStore URI:** `ACTION_PICK` / `ACTION_OPEN_DOCUMENT` veya kendi
     `MediaStore.Images` sorgumuzdan gelen `content://media/external/images/media/<id>` URI'si.
     API 29+'da GPS için `ACCESS_MEDIA_LOCATION` runtime izni +
     `MediaStore.setRequireOriginal(uri)` gerekir.
   - **Yol B — Photo Picker:** `PickVisualMedia` / `ACTION_PICK_IMAGES` (API 33+ yerleşik;
     eski sürümlerde AndroidX Activity aracılığıyla Play services backport'u). Dönen URI genelde
     `content://media/picker/...` gibi MediaStore olmayan bir sağlayıcıdır; `setRequireOriginal`
     uygulanamaz. Photo Picker seçilen öğe için tam bayt/EXIF verebilir ama konum redaksiyonu
     sürüm/üretici tarafından değişebilir — **doğrulanmalı**.
2. **(b) Bayt bütünlüğü:** Orijinal baytları değiştirmeden kopyalayıp SHA-256 eşitliğini
   doğrulayabiliyor muyuz? (Kopya 1: uygulama içi geçici dosya; Kopya 2: uçtan uca — galeriden oku →
   backend'e yükle → indir → galeriye yaz → tekrar oku.)
3. **(c) Galeriye yazma:** `MediaStore`'a orijinal baytlarla `DATE_TAKEN` verilerek yazılan dosya
   galeride doğru gün/saatte görünüyor mu, haritada konum çıkıyor mu, SHA-256 korunuyor mu?
4. **(d) Formatlar:** Aynı deneyler **JPEG** ve **HEIC** için ayrı ayrı.

## 2. Ön bilgi / hipotezler (cihazda doğrulanacak varsayımlar)

Aşağıdakiler Android dokümantasyonu ve platform davranışına dair **literatür bilgisidir**; bu spike
bunları sahada kanıtlamak içindir. "Doğrulandı" değildir.

| # | Hipotez | Neden önemli | Sonuç (bekliyor) |
|---|---|---|---|
| H1 | API 29+ MediaStore URI'sinde `ExifInterface` doğrudan açılınca GPS etiketleri redakte gelebilir; `ACCESS_MEDIA_LOCATION` + `MediaStore.setRequireOriginal(uri)` ile orijinal kaynak okunur. | Okuma yolu seçimi, manifest izni | Bekliyor |
| H2 | Photo Picker URI'si MediaStore URI'si değildir; `setRequireOriginal` ya hata verir ya etkisizdir. Buna rağmen izin gerektirmeden seçilen öğenin EXIF'ini verebilir (sürüme göre değişir). | Kullanıcı izni UX'i + GPS kalitesi | Bekliyor |
| H3 | `MediaStore.setRequireOriginal` için `ACCESS_MEDIA_LOCATION` runtime izni gerekir; izin yoksa `SecurityException` veya redakte EXIF döner. | İzin istek akışı | Bekliyor |
| H4 | `contentResolver.openInputStream(uri)` ham baytları döndürür; `BitmapFactory.decodeStream` ile değil, doğrudan kopyalanırsa SHA-256 korunur. | "Orijinal bayt bayt değişmez" ilkesi | Bekliyor |
| H5 | `MediaStore.Images.Media` insert'te `IS_PENDING=1 → bayt yaz → IS_PENDING=0` akışı API 29+ için izinsiz çalışır; `RELATIVE_PATH=Pictures/OrtakGaleri` altına yazılır. | Galeriye kaydetme (F5) | Bekliyor |
| H6 | `DATE_TAKEN` milisaniye epoch bekler; galeri sıralaması bazı uygulamalarda EXIF `DateTimeOriginal`'i, bazılarında `DATE_TAKEN`/`DATE_MODIFIED`'i kullanır. İkisi birlikte tutarlı olmalı. | Galeride doğru gün/saat | Bekliyor |
| H7 | HEIC baytları `image/heic` + `.heic` ile yazıldığında MediaStore baytları değiştirmez; `ExifInterface` HEIC'i API 28+ okur; `BitmapFactory` decode edebilir. | JPEG/HEIC ayrı desteği | Bekliyor |
| H8 | Zaman dilimi: `DateTimeOriginal` yerel duvar saati (saat dilimi bilgisi taşımaz); epoch'a çevirirken cihazın o anki saat dilimi kullanılmalı; `DATE_TAKEN` epoch ms olarak yazılmalı. | Sıralama kayması | Bekliyor |

## 3. Deney matrisi (cihazda çalıştırılacak)

Her hücre gerçek cihazda, en az iki Android sürümünde (ör. API 29/30 ve API 33/34+) ve mümkünse
iki farklı üreticide (AOSP/Pixel + OEM) tekrarlanmalı. Sonuç sütunları: **Geçti / Kaldı / Kısmi**;
şimdilik hepsi **BEKLİYOR**.

### 3.1 Okuma ve EXIF

| ID | Deney | Girdi | Ölçüm | Durum |
|---|---|---|---|---|
| S1-a1 | Klasik MediaStore URI + izinsiz okuma | GPS'li JPEG & HEIC | `ExifInterface` GPS lat/lon, `DateTimeOriginal` geliyor mu? | ☐ Bekliyor |
| S1-a2 | Klasik MediaStore URI + `ACCESS_MEDIA_LOCATION` + `setRequireOriginal` | GPS'li JPEG & HEIC | GPS lat/lon ve `DateTimeOriginal` tam geliyor mu? `SecurityException` var mı? | ☐ Bekliyor |
| S1-a3 | Photo Picker URI'si (izin yok) | GPS'li JPEG & HEIC | GPS lat/lon, `DateTimeOriginal` geliyor mu? URI şeması ne? | ☐ Bekliyor |
| S1-a4 | Photo Picker URI'sine `setRequireOriginal` çağrısı | Photo Picker URI | Hata/etkisiz mi? | ☐ Bekliyor |
| S1-a5 | `ACTION_OPEN_DOCUMENT` (SAF) ile seçim | GPS'li JPEG & HEIC | GPS geliyor mu? (alternatif yol) | ☐ Bekliyor |

### 3.2 Bayt kopyalama ve SHA-256

| ID | Deney | Ölçüm | Durum |
|---|---|---|---|
| S1-b1 | Okunan orijinali `filesDir/cache`e doğrudan `InputStream→OutputStream` kopyala | Orijinal dosya SHA-256 (adb ile çekilen veya referans) == kopya SHA-256 | ☐ Bekliyor |
| S1-b2 | `setRequireOriginal` ile açılan URI'den oku → kopyala | SHA-256 eşit mi? (requireOriginal akışı baytı değiştiriyor mu?) | ☐ Bekliyor |
| S1-b3 | Uçtan uca: oku → `LocalDisk` backend'e yükle → indir → `MediaStoreGalleryWriter` ile galeriye yaz → yeni URI'den oku | 4 noktada SHA-256 eşit (orijinal, kopya, indirilen, galerideki) | ☐ Bekliyor |
| S1-b4 | Aynı akış HEIC ile | SHA-256 eşit mi? MediaStore dönüştürme/transcode yapıyor mu? | ☐ Bekliyor |

### 3.3 Galeriye yazma (`MediaStoreGalleryWriter`)

| ID | Deney | Ölçüm | Durum |
|---|---|---|---|
| S1-c1 | EXIF'i olan JPEG'i `DATE_TAKEN = DateTimeOriginal` ile yaz | Galeride gün/saat doğru mu? Sıralama doğru mu? | ☐ Bekliyor |
| S1-c2 | EXIF'i olmayan JPEG'e `DATE_TAKEN = 2020-01-02 03:04` yaz | Galeri `DATE_TAKEN`'ı mı kullanıyor? | ☐ Bekliyor |
| S1-c3 | GPS'li JPEG yaz | Galeri "haritada göster" konumu görüyor mu? Konum EXIF'te hâlâ duruyor mu (yeniden okuma)? | ☐ Bekliyor |
| S1-c4 | `RELATIVE_PATH=Pictures/OrtakGaleri` + `DISPLAY_NAME` çakışması (aynı isim iki kez) | MediaStore otomatik yeniden adlandırıyor mu? | ☐ Bekliyor |
| S1-c5 | `IS_PENDING=1` sırasında yazma hatası / iptal | Yarım kayıt kalıyor mu; `delete` ile temizlenebiliyor mu? | ☐ Bekliyor |
| S1-c6 | HEIC'i `image/heic` + `.heic` + `DATE_TAKEN` ile yaz | Galeri gösteriyor mu? SHA-256 korunuyor mu? | ☐ Bekliyor |
| S1-c7 | API 29 ile API 33+ farkı (`VOLUME_EXTERNAL_PRIMARY` vs `EXTERNAL_CONTENT_URI`, `DATE_TAKEN` yazımı) | Her sürümde çalışıyor mu? | ☐ Bekliyor |

### 3.4 WhatsApp / indirilen / bulut kaynaklı kenar durumlar

| ID | Deney | Ölçüm | Durum |
|---|---|---|---|
| S1-d1 | `Pictures/WhatsApp` veya `Download` altındaki dosya | `setRequireOriginal` çalışıyor mu, GPS var mı? | ☐ Bekliyor |
| S1-d2 | Bulut (Google Photos) yedekli, cihazda olmayan öğe | `openInputStream` başarılı mı / hata mı? | ☐ Bekliyor |
| S1-d3 | `DATE_TAKEN` sütunu `null` olan eski dosya | Galeri tarihi ne gösteriyor? | ☐ Bekliyor |

## 4. Cihazda adım adım protokol

Makinede Android SDK yok; cihaz bağlandığında:

1. **Fixture üret** (host):
   ```bash
   python3 spikes/s1-mediastore/tools/make_fixture_jpeg.py \
       --out spikes/s1-mediastore/fixtures --gps 41.0082,28.9784 \
       --datetime "2024:05:17 14:23:45" --name s1_gps.jpg
   ```
   Bu, EXIF'i gömülü 1×1 JPEG üretir (GPS + `DateTimeOriginal`). Gerçekçi boyut için cihazdaki
   kamera fotoğrafı da kullanılmalı (HEIC için cihaz kamerası gerekir; emülatörde HEIC nadirdir).
2. **Cihaza it ve MediaStore'u tara:**
   ```bash
   adb push spikes/s1-mediastore/fixtures/s1_gps.jpg /sdcard/Pictures/S1Spike/
   adb shell content call --uri content://media --method scan_volume --arg external_primary
   # veya: adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/S1Spike/s1_gps.jpg
   ```
3. **Orijinal SHA-256 referansı** (host'ta):
   ```bash
   sha256sum spikes/s1-mediastore/fixtures/s1_gps.jpg
   ```
4. **Spike uygulaması/testi:** `spikes/s1-mediastore/androidTest/MediaStoreExifSpikeTest.kt`
   dosyasını geçici bir `androidTest` kaynağına (`app/src/androidTest/java/...` — spike süresince,
   sonra kaldırılır) kopyala ve `connectedDebugAndroidTest` ile çalıştır. Alternatif: aynı testi
   küçük bir spike APK'sında çalıştır. Test `Build.MODEL`, `Build.VERSION.SDK_INT` ve her deneyin
   çıktısını `Log.i("S1Spike", ...)` + cihaz içi `filesDir/s1_spike_report.txt` dosyasına yazar.
5. **Raporu çek ve bu belgeye işle:**
   ```bash
   adb shell run-as com.example.ortakgaleri cat files/s1_spike_report.txt
   # veya testin dışa aktardığı dosyayı çek
   ```
6. **Galeri kontrolü (manuel):** `S1Spike` uygulamasının yazdığı `Pictures/OrtakGaleri/*` dosyalarını
   cihazın Galeri/Photos uygulamasında aç; tarih gruplaması, harita konumu ve oynatma/çözme
   (HEIC) kontrol edilir. Orijinallerle SHA-256 karşılaştırması için:
   ```bash
   adb shell content query --uri content://media/external/images/media --projection _id:_display_name:date_taken:relative_path:mime_type
   ```
7. Her hücreyi §3 tablolarında **Geçti / Kaldı / Kısmi** yap ve gözlemi (cihaz, API, OEM) yaz.

## 5. Karar kapısı (bulgular geldiğinde uygulanacak)

Kararlar deney sonuçlarına bağlanacak; aşağıdakiler **önceden tanımlanmış karar kuralıdır**, sonuç
değildir.

1. **Seçim yolu (S1-a1…a3):**
   - Klasik MediaStore + `ACCESS_MEDIA_LOCATION` + `setRequireOriginal` GPS'i güvenilir veriyorsa
     (S1-a2 Geçti ve S1-a3'ten daha iyiyse) → **vurgulanan yol klasik MediaStore URI'sidir**;
     izin gerekçesi ekranda açıklanır. Photo Picker yalnızca GPS'siz hızlı seçim alternatifi olur.
   - Photo Picker izin istemeden tam EXIF + GPS veriyorsa (S1-a3 Geçti) → **Photo Picker tercih
     edilir**; `setRequireOriginal` yalnızca gelen URI MediaStore URI'si ise koşullu çağrılır.
   - İkisi de GPS'i redakte ediyorsa → orijinal yine yüklenir; EXIF konum alanları boş kalır,
     gizlilik notu güncellenir.
2. **Yazma yolu (S1-c1…c7):** `MediaStoreGalleryWriter` iki adımlı (pending → yaz → publish)
   yaklaşımıyla yazılır. `DATE_TAKEN` galeride doğru sıralama vermezse EXIF'teki
   `DateTimeOriginal` zaten dosyada olduğu için ek düzeltme denenir; yine olmazsa dosya
   `Pictures/OrtakGaleri` altına yazılır ve sınırlama rapora not edilir.
   Hiçbir koşulda SHA-256 eşitliği bozulmazsa (transcode tespit edilirse) yazım **uygulama
   klasörüne indirme**ye düşülür (yol haritası Kesme Sırası #1: "Gerçek MediaStore yazımı →
   uygulama klasörüne indir, rapora gelecek çalışma notu").
3. **HEIC (S1-b4, S1-c6):** MediaStore HEIC'i transcode ediyorsa HEIC için orijinal indirme
   dosya olarak `filesDir/exports` altına düşer; galeriye yazma yalnızca JPEG için açılır. Bu
   durum raporda açıkça belirtilir.
4. **Bayt eşitliği (S1-b1…b4):** herhangi bir aşamada eşitsizlik çıkarsa önce hangi katmanın
   dönüştürdüğü izole edilir (okuma / backend / MediaStore); dönüştüren katman atlanır.

## 6. Kod tarafına yansıması (bu spike'tan bağımsız olarak yazılanlar)

- `platform/ExifInterfaceReader`: `ExifReader.read(bytes)` ham EXIF etiketlerini döndürür;
  `readFromUri(contentResolver, uri, preferOriginal)` API 29+ için `MediaStore.setRequireOriginal(uri)`
  dener, `SecurityException`/`IllegalArgumentException`/okuma hatasında düz URI'ye düşer ve sonucu
  `ExifUriReadResult(metadata, usedRequireOriginal, error)` ile döndürür. GPS ayrıca ondalık
  derece (`GPSLatitudeDegrees`/`GPSLongitudeDegrees`) olarak eklenir. Hangi yolun kullanıldığı
  çağıran tarafından görülebilir; cihaz davranışı bekliyor.
- `platform/MediaStoreGalleryWriter`: domain `GalleryWriter` portunu doğrudan uygular
  (`write(media, bytes, exif)`); EXIF `DateTimeOriginal` → `DATE_TAKEN` dönüşümü
  `dateTakenFromExif` yardımcısıyla yapılır, tarih yoksa `MediaItem.uploadedAt`/`Clock.now()`
  devreye girer. Alt düzeyde `writeOriginal(GalleryWriteRequest(displayName, mimeType, bytes,
  dateTaken))` → `IS_PENDING=1 → openOutputStream("w") → IS_PENDING=0`; `RELATIVE_PATH`
  (`Pictures/OrtakGaleri`), `DATE_TAKEN` (epoch ms), `DISPLAY_NAME` + `MIME_TYPE`
  (`image/jpeg` / `image/heic`); `verifyReadBack` açıkken SHA-256 + boyut geri okunur,
  uyuşmazlıkta kayıt silinip `GalleryIntegrityException` atılır; herhangi bir hata yarım kaydı
  `delete` eder. Uzantı ekleme/temizleme, SHA-256 ve EXIF tarih ayrıştırma yardımcıları JVM'de
  test edilir; gerçek MediaStore yazımı cihazda bekliyor.
- `data/upload/ThumbnailUploader` + `AndroidWebpThumbnailEncoder`: thumbnail WebP hedefi ~50 KB;
  HEIC decode `BitmapFactory` ile denenir, başarısızsa thumbnail üretilmeden devam edilir (orijinal
  yine yüklenir). Orijinal → thumbnail anahtarı `<originalKey>.thumb.webp`; thumbnail hatası
  orijinal yüklemeyi başarısız etmez.

## 7. Bulguların işleneceği yer

- Bu dosyanın §2–§3 tabloları (her hücrenin durumu + cihaz/API notu).
- `task` / yol haritası T1b.1 onay kutusu.
- Gerekirse `docs/ROADMAP.md` §5 ve §13 açık sorular ("Photo Picker mı klasik MediaStore mu?").
- `docs/pattern-decisions.md` güvenlik/gizlilik bölümü: GPS EXIF riski bulguları.

## 8. Ortam durumu (bu çalışma anı)

- Android cihaz / emülatör / `adb`: **yok** — bu nedenle hiçbir cihaz deneyi çalıştırılmadı; bu
  belge **cihazda doğrulama bekleyen plan**dır.
- JDK 17 + Android SDK (`compileSdk 35`, build-tools) yalnızca **derleme ve JVM birim testleri**
  için `/tmp/opencode/toolchain` altında mevcuttur; MediaStore/EXIF/Bitmap davranışını kanıtlamaz.
- Host araçları (`make_fixture_jpeg.py`, `sha256_compare.py`) çalıştırıldı; fixture üretildi.
  Instrumentation testi (`spikes/s1-mediastore/androidTest/MediaStoreExifSpikeTest.kt`) cihaz
  olmadığı için çalıştırılmadı.
- Spike malzemesi `spikes/s1-mediastore/` altında hazırdır; cihaz bağlanınca §4 uygulanır.
