# Synchron Ortak Galeri — Demo Senaryosu

> Kısa, uygulanabilir 3 akışlı demo. Kod ve mevcut tasarım belgeleri değiştirilmez;
> kalıp kanıtları `docs/pattern-decisions.md` ile eşleşir.

## 1. Ön koşullar

- **APK:** GitHub Actions → `Android CI` işi → `app-debug` artifact'ı indirilir
  (`app/build/outputs/apk/debug/*.apk`). Cihaza/emülatöre kurulur.
- **Cihaz:** Android 10+ (minSdk 29). İnternet gerekmez; demo ailesi `LocalDiskBackendFactory`
  ve cihaz içi depolamayı kullanır.
- **Başlangıç:** Uygulama açıldığında “Klasörlerim” ekranında boş klasör listesi ve
  “Henüz bir klasör yok…” boş durum metni görünür.
- **Not:** Photo Picker için ek depolama izni gerekmez; seçilen görselin baytları olduğu gibi
  yükleme hattına verilir.

## 2. Demo senaryosu (ekran ekran)

### Akış 1 — Klasörler: oluştur, alt albüm aç, medya ekle, indir

1. **Kök klasör oluştur:** “Yeni klasör adı” alanına bir ad yaz (ör. `Gezi`), **Oluştur**'a bas.
   - *Gözlem:* “Klasörleriniz (1)” listesinde `Gezi` kartı, medya sayısı ve bayt boyutu görünür;
     işlem sırasında ilerleme çubuğu + “İşleniyor…” ve sonuçta “Klasör oluşturuldu” mesajı.
   - *Kalıp kanıtı:* **Abstract Factory** — `LocalDiskBackendFactory` demo ailesini üretir;
     aynı sözleşme testlerde `InMemoryBackendFactory` ile doğrulanır.
2. **Alt albüm aç:** `Gezi` kartına dokun. “Alt klasör adı” alanına `Gün 1` yazıp **Alt klasör**'e
   bas. Oluşan alt albüm kartına dokunarak içine gir; **← Geri** ile üst albüme dön.
   - *Gözlem:* Alt albüm sayısı/boyutu üst albüm özetine yansır; boş klasörde
     “Bu klasörde henüz medya yok.” görünür.
   - *Kalıp kanıtı:* **Composite** — `Album` iç düğüm, `MediaItem` yaprak; sayım/boyut özyinelemeli.
3. **Medya ekle:** Bir klasördetayında **Medya Ekle**'ye bas, sistem Photo Picker'dan bir fotoğraf
   seç. Yükleme boyunca ilerleme göstergesi görünür; sonuçta “Yüklendi: …” mesajı ve medya kartı
   listeye eklenir. Hata durumunda mesaj kırmızı renkte ve **Kapat** ile temizlenebilir;
   picker okuma hatası da aynı mesaj alanında gösterilir.
   - *Gözlem:* Medya adı, MIME türü ve boyut kartta görünür; liste canlıdır.
   - *Kalıp kanıtı:* **Decorator** — `ThumbnailUploader(ExifExtractingUploader(ChecksumUploader(RawUploader(storage))))`
     sırasıyla checksum, EXIF ve thumbnail adımlarını orijinali değiştirmeden uygular.
4. **Orijinali indir:** Medya kartındaki **Orijinali İndir**'e bas.
   - *Gözlem:* “Orijinal galeriye kaydedildi” veya “Orijinal uygulama klasörüne indirildi” mesajı
     ve konum bilgisi görünür.
   - *Kalıp kanıtı:* **Proxy** — `OriginalMediaProxy` orijinali önbellek/`MediaStorage` üzerinden
     sağlar; `AccessControlProxy` rol/durum kapısını uygular; `GalleryWriter` MediaStore'a yazar,
     başarısız olursa uygulama klasörüne dosya yazılır.

### Akış 2 — Etkinlik: başlat, katılım kodu, geri sayım

1. “Klasörlerim” üst çubuğundan **Etkinlik**'e git.
2. **Etkinlik adı** yaz (ör. `Hafta Sonu`) ve **Süre (dakika)** gir (ör. `2`), **Etkinliği Başlat**'a bas.
   - *Gözlem:* Form meşgulken kilitlenir; “Etkinlik oluşturuluyor…” göstergesi görünür.
3. Başlatma tamamlanınca etkinlik kartında ad, durum etiketi, **6 haneli katılım kodu** ve
   `Kalan süre: MM:SS` biçiminde canlı geri sayım görünür.
   - *Gözlem:* Geri sayım her saniye azalır; durum `Etkinlik devam ediyor` (Active) olarak başlar.
   - *Kalıp kanıtı:* **State** — `EventState` (`Scheduled → Active → Ended/Expired`),
     `advance(now, schedule)` saf hesaplama yapar; `EventViewModel` sayacı `Clock` ile üretir.
4. Süre bitene kadar bekle.
   - *Gözlem:* Durum `Etkinlik bitti (salt okunur)` (Ended) veya sözleşme penceresi dışındaysa
     `Etkinlik süresi doldu` (Expired) olur; sayaç `Süre doldu: 00:00` gösterir ve ticker durur.
   - *Kalıp kanıtı:* State geçişi `EventLifecycleService.sync` ile kalıcı kayda işlenir.

### Akış 3 — Galeri Aktar: seç, yükle, ikinci oturumda gör, indir

1. “Klasörlerim” üst çubuğundan **Galeri Aktar**'a git. Bu ekran kendi
   `GalleryViewModel` oturumuyla açılır.
2. Yükleme yapılacak klasörü listeden seç.
3. **Galeriden Seç ve Yükle**'ye bas ve galeriden bir fotoğraf seç.
   - *Gözlem:* İlerleme göstergesi görünür; yükleme tamamlanınca medya “Klasördeki medya (canlı · 1)”
     listesinde belirir.
4. **İkinci oturum doğrulaması:** **← Geri** ile klasör listesine dön, **Galeri Aktar**'ı tekrar
   açıp aynı klasöre gir (veya uygulamayı yeniden başlatıp klasörü aç). Yüklenen medya
   diskten tekrar yüklenir; bekleyen ekranda canlı event akışı da listeyi tazeler.
   - *Gözlem:* Medya yalnızca ilk oturumda değil, ikinci oturumda da canlı/güncel olarak görünür.
   - *Kalıp kanıtı:* **Observer** — `FolderChannel : Subject<FolderEvent>`, `Subject.asFlow()` UI
     adaptörü ve `FolderEventStream`; repository + `StateFlow` tek doğruluk kaynağıdır.
5. Medya kartında **Orijinali İndir**'e bas.
   - *Gözlem:* Yükleme öncesi seçilen orijinal baytlar indirilir; galeriye/uygulama klasörüne
     yazıldığı konum mesajı görünür.
   - *Kalıp kanıtı:* **Proxy** — `OriginalMediaProxy` orijinali döndürür, `GalleryWriter` yazar.

## 3. CI doğrulama notu

GitHub Actions `.github/workflows/android.yml` akışında:

- `./gradlew test --stacktrace` → `:domain` ve `:app` birim testleri çalışır.
- `./gradlew assembleDebug --stacktrace` → debug APK üretilir.
- **test-reports** artifact'ı (her durumda): `domain/build/reports/tests/`,
  `domain/build/test-results/`, `app/build/reports/tests/`, `app/build/test-results/`.
- **app-debug** artifact'ı (başarılı build'de): `app/build/outputs/apk/debug/*.apk`.
- Demo APK'sı `app-debug` artifact'ından indirilir; test sonuçları `test-reports` içinden okunur.

## 4. Bilinen kısıtlar

- **MediaStore / EXIF gerçek cihaz doğrulaması pending:** spike notları
  (`docs/spikes/mediastore.md` ve ilgili spike dosyaları) cihazda doğrulanmayı bekliyor; JVM
  testleri adapter/dekoratör davranışını kapsar.
- **Command kuyruğu** ve **F7 swipe ile ayıklama** esnek fazda olup bu 3 akışlık asgari demoya
  dahil değildir.
- **Supabase opsiyoneldir** ve mevcut kodda yoktur/bu demoya dahil değildir; demo tamamen
  çevrimdışı `LocalDiskBackendFactory` ailesiyle çalışır.
