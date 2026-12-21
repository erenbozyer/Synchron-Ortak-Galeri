# Diyagram Çıktıları (Rendered)

Bu klasör, `docs/diagrams/*.puml` kaynaklarının render edilmiş kopyalarını ve render talimatlarını
tutar. Kaynak `.puml` dosyaları **tek doğruluk kaynağıdır**; çıktılar yeniden üretilebilir.

## Kaynak diyagramlar

| Kaynak | İçerik | Öncelik |
|---|---|---|
| `docs/diagrams/usecase.puml` | Aktörler (Üye, Yönetici, Misafir, Zamanlayıcı) ve asgari kapsam use case'leri | asgari |
| `docs/diagrams/class-domain.puml` | Composite + State + Observer (`GalleryNode`/`Album`/`MediaItem`, `EventState`, `FolderChannel`) | asgari |
| `docs/diagrams/class-transfer.puml` | Decorator + Strategy + Proxy; esnek fazda Command | asgari |
| `docs/diagrams/class-infra.puml` | Abstract Factory + Adapter + contract testleri (`InMemoryBackendFactory`, `LocalDiskBackendFactory`) | asgari |
| `docs/diagrams/state-event.puml` | Etkinlik yaşam döngüsü geçişleri ve K-1 | asgari |
| `docs/diagrams/seq-upload.puml` | Yükleme: decorator hattı → `StoragePolicy` → kalıcılık/Observer | asgari |
| `docs/diagrams/seq-preview-original.puml` | Önizleme gezinme ve orijinal indirme/kaydetme (Proxy) | asgari |
| `docs/diagrams/seq-event-end.puml` | Uzlaştırma → State geçişi → bildirim → K-1 silme | asgari |

> Esnek fazdaki `seq-guest-join.puml`, `seq-swipe-save.puml`, `component.puml` bu teslimde
> yoktur; ilgili özellikler (kodla katılım, swipe/Command UI'ı, component diyagramı) esnek
> fazda eklenir. `class-transfer.puml` ve `class-infra.puml` esnek faz altyapısını not olarak
> gösterir.

## Gereksinimler

- Java 17+ (bu ortamda `/tmp/opencode/toolchain/jdk/bin/java`)
- PlantUML (bu ortamda `/tmp/opencode/plantuml.jar`, sürüm 1.2024.7)
- Sınıf/durum/use-case diyagramları için Graphviz `dot` (PlantUML'in varsayılan Svek motoru)
  **veya** PlantUML'in yerleşik **Smetana** motoru (`-Playout=smetana`)

## Render komutları

### Graphviz `dot` kurulu ortamda

```bash
cd /home/ubuntu/projeler/ortak-galeri
plantuml -tsvg docs/diagrams/*.puml        # SVG
plantuml -tpng docs/diagrams/*.puml        # PNG
```

Çıktıları bu klasöre almak için:

```bash
plantuml -tsvg -o docs/diagrams/rendered docs/diagrams/*.puml
```

### Graphviz yoksa (Smetana ile)

Bu makinede `/opt/local/bin/dot` bulunmadığı için Smetana motoru kullanılmıştır:

```bash
cd /home/ubuntu/projeler/ortak-galeri
/tmp/opencode/toolchain/jdk/bin/java -Djava.awt.headless=true \
  -jar /tmp/opencode/plantuml.jar -Playout=smetana -tsvg \
  -o docs/diagrams/rendered docs/diagrams/*.puml
```

Yalnızca sözdizimi doğrulaması (çıktıyı geçici klasöre yaz):

```bash
rm -rf /tmp/opencode/pumlcheck && mkdir -p /tmp/opencode/pumlcheck
/tmp/opencode/toolchain/jdk/bin/java -Djava.awt.headless=true \
  -jar /tmp/opencode/plantuml.jar -Playout=smetana -tsvg \
  -o /tmp/opencode/pumlcheck docs/diagrams/*.puml
ls -l /tmp/opencode/pumlcheck
```

Smetana yalnızca yerleşim (layout) motorunu değiştirir; PlantUML sözdizimi ve diyagram
içeriği aynıdır. Sınıf/use-case diyagramlarında Graphviz'e göre daha sade bir yerleşim üretir.

## Doğrulama adımları

1. Yukarıdaki komutla tüm `.puml` dosyalarını derle; komut **çıkış kodu 0** ile bitmeli ve
   her kaynak için bir `.svg` üretilmelidir.
2. Üretilen `.svg` içinde `Syntax Error` / `Cannot run program` metni olmadığını kontrol et:

   ```bash
   grep -ilE 'syntax error|cannot run program' docs/diagrams/rendered/*.svg || true
   ```

3. Diyagram sınıf adlarını koddaki gerçek sınıflarla karşılaştır:
   - Domain: `domain/src/main/kotlin/com/example/ortakgaleri/domain/**`
   - Uygulama: `app/src/main/java/com/example/ortakgaleri/**`
   - Testler: `domain/src/test/**`, `app/src/test/**`

   Özellikle `AccessControlProxy`, `AccessControlPolicy`, `OriginalMediaProxy`, `FolderChannel`,
   `MediaUploader`, `UploadRequest`, `MediaUploadResult`, `InMemoryBackendFactory`,
   `LocalDiskBackendFactory`, `MediaStorageContractTest` adları güncel tutulmalıdır.

4. `docs/pattern-decisions.md` içindeki izlenebilirlik matrisinin satırlarını ve
   `docs/diagrams/state-event.puml` K-1 notlarını kontrol et.

## Bu teslimde üretilenler

Bu klasörde `render.sh` (Smetana fallback dahil) ve `*.svg` çıktıları bulunur. Komutlar
çalıştırıldığı makinede Graphviz bulunmadığından SVG'ler `-Playout=smetana` ile üretilmiştir;
Graphviz kurulu bir makinede aynı `.puml` kaynaklarından tekrar üretilebilir.
