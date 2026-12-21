# Spike malzemeleri (G1.3)

Bu dizin, yol haritasındaki riskli noktalar için **atılabilir spike** malzemesidir; üretim kodu
değildir. Bu makinede Android cihaz/emülatör ve `adb` yoktur; buradaki hiçbir cihaz deneyi
çalıştırılmadı, hepsi **cihazda doğrulama bekliyor**. (JDK 17 + Android SDK derleme/JVM testleri
için vardır; instrumentation testleri cihaz olmadan çalıştırılamaz.)

| Spike | Yol haritası | Belge | Malzeme |
|---|---|---|---|
| **S1 — MediaStore / EXIF** | T1b.1 (G1.3) | [`docs/spikes/mediastore.md`](../../docs/spikes/mediastore.md) | `s1-mediastore/` |
| **S2 — WorkManager** | T1b.2 (G1.3 mini kontrol) | [`docs/spikes/workmanager.md`](../../docs/spikes/workmanager.md) | `s2-workmanager/` |

## S1 malzemesi (`s1-mediastore/`)

- `tools/make_fixture_jpeg.py` — Pillow gerektirmeyen, GPS + `DateTimeOriginal` EXIF'i gömülü
  1×1 JPEG fixture üretir; SHA-256 yazar. (Host'ta çalışır, doğrulandı.)
- `tools/sha256_compare.py` — Dosyaların SHA-256'sını yazdırır / referansla karşılaştırır.
  (Host'ta çalışır.)
- `androidTest/MediaStoreExifSpikeTest.kt` — Cihazda çalıştırılacak instrumentation testi
  iskeleti: klasik MediaStore URI vs Photo Picker, `ACCESS_MEDIA_LOCATION` +
  `setRequireOriginal()`, orijinal bayt kopyalama + SHA-256, `DATE_TAKEN` ile MediaStore'a yazma,
  JPEG ve HEIC. **Bu makinede derlenmedi/çalıştırılmadı.**
- `fixtures/` — üretilen fixture'lar (`make_fixture_jpeg.py` çıktısı; gerekirse yeniden üretilir).

Hızlı başlangıç:

```bash
# 1) Fixture üret (host)
python3 spikes/s1-mediastore/tools/make_fixture_jpeg.py \
  --out spikes/s1-mediastore/fixtures \
  --gps 41.0082,28.9784 --datetime "2024:05:17 14:23:45" --name s1_gps.jpg

# 2) Cihaza it + tara (cihaz bağlanınca)
adb push spikes/s1-mediastore/fixtures/s1_gps.jpg /sdcard/Pictures/S1Spike/
adb shell content call --uri content://media --method scan_volume --arg external_primary

# 3) Testi cihazda çalıştır (adb, izinler ve tam adımlar docs/spikes/mediastore.md §4)
```

## S2 malzemesi (`s2-workmanager/`)

- `androidTest/WorkManagerSpikeTest.kt` — 2 dk gecikmeli iş + iptal, süreç öldürme, `Result.retry()`
  backoff, `.part` temizliği, periyodik 15 dk sınırı deneylerinin cihaz testi iskeleti.
  **Bu makinede derlenmedi/çalıştırılmadı.**

## Durum özeti

| Deney | Durum |
|---|---|
| S1 (a) klasik MediaStore vs Photo Picker, GPS + DateTimeOriginal | ☐ Bekliyor (cihaz) |
| S1 (b) bayt bayt kopya + SHA-256 eşitliği | ☐ Bekliyor (cihaz) |
| S1 (c) `MediaStore`'a `DATE_TAKEN` ile yazma | ☐ Bekliyor (cihaz) |
| S1 (d) JPEG ve HEIC ayrı ayrı | ☐ Bekliyor (cihaz) |
| S2 tüm deneyler | ☐ Bekliyor (cihaz) |
