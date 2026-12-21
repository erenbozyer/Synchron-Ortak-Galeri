# Synchron Ortak Galeri — Uygulama İkonu Önerileri

Dört farklı yön, 512×512 SVG kaynak + PNG önizleme olarak `docs/icons/` altında.
Renkler uygulamanın mevcut Material 3 paletiyle uyumludur (teal `#14B8A6`,
indigo `#2B2D6E`, amber `#FFC46B`, kırmızı-mercan `#FF6B6B`).

| # | Dosya | Fikir | Neden iyi çalışır |
|---|-------|-------|-------------------|
| 1 | `01-paylasilan-album` | Üst üste iki fotoğraf kartı + etrafında dönen amber senkron okları | Paylaşılan albüm ve senkronizasyonu tek bakışta anlatır; teal→indigo gradyan canlıdır |
| 2 | `02-s-photo-monogram` | S harfi + ortasında küçük fotoğraf karosu | Marka adı "Synchron"a doğrudan gönderme; sıcak mercan→amber gradyan mağazada öne çıkar |
| 3 | `03-grup-lensi` | Mint halkalı lens + diyafram altıgeni içinde iki kişi | Grup + fotoğrafçılık birleşimi; koyu lacivert zemin açık temada da koyu temada da okunur |
| 4 | `04-klasor-senkron` | Fotoğrafların süzüldüğü mavi klasör + mint yenileme rozeti | Klasör/etkinlik yapısını ve senkronu vurgular; açık zeminli, sakin bir alternatif |

## Uygulamaya bağlama (seçilen ikon için)

Android adaptive icon 108×108 dp tuval bekler; güvenli alan merkezdeki 66×66 dp'dir.
Bir öneri seçildiğinde:

1. SVG'nin arka planı `res/values/colors.xml` içindeki `ic_launcher_background`
   olur; ön plan (ikon gövdesi) `res/drawable/ic_launcher_foreground.xml`
   VectorDrawable'a dönüştürülür.
2. `res/mipmap-anydpi-v26/ic_launcher.xml` ve `ic_launcher_round.xml` aynı
   `<background>` + `<foreground>` referanslarını kullanır.
3. Öneri 1 ve 3'ün gradyan arka planı için adaptive icon yerine
   `mipmap-xxxhdpi` PNG'leri (512×512 kaynaktan üretilmiş) de kullanılabilir.

Not: Bu dosyalar öneri taslaklarıdır; uygulamanın mevcut launcher ikonu
değiştirilmedi. Seçim yapıldığında ilgili SVG aktif ikona dönüştürülecektir.
