#!/usr/bin/env bash
# Ortak Galeri — PlantUML diyagramlarını docs/diagrams/rendered altına render eder.
# Graphviz 'dot' varsa varsayılan Svek motoru, yoksa PlantUML'in Smetana motoru kullanılır.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
SRC_DIR="$ROOT_DIR/docs/diagrams"
OUT_DIR="$SRC_DIR/rendered"
PLANTUML_JAR="${PLANTUML_JAR:-/tmp/opencode/plantuml.jar}"
JAVA_BIN="${JAVA_BIN:-/tmp/opencode/toolchain/jdk/bin/java}"

if command -v dot >/dev/null 2>&1; then
  LAYOUT_ARGS=()
else
  echo "Graphviz 'dot' bulunamadı; Smetana motoru kullanılıyor." >&2
  LAYOUT_ARGS=(-Playout=smetana)
fi

if [[ -x "$JAVA_BIN" && -f "$PLANTUML_JAR" ]]; then
  "$JAVA_BIN" -Djava.awt.headless=true -jar "$PLANTUML_JAR" \
    "${LAYOUT_ARGS[@]}" -tsvg -o "$OUT_DIR" "$SRC_DIR"/*.puml
elif command -v plantuml >/dev/null 2>&1; then
  plantuml "${LAYOUT_ARGS[@]}" -tsvg -o "$OUT_DIR" "$SRC_DIR"/*.puml
else
  echo "PlantUML bulunamadı: PLANTUML_JAR veya PATH üzerinde plantuml gerekli." >&2
  exit 1
fi

echo "Tamamlandı: $OUT_DIR"
ls -l "$OUT_DIR"/*.svg
