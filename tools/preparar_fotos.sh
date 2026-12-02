#!/bin/bash
# Mete las fotos de estudio dentro de la app para que se vean sin conexión desde el primer
# arranque. Las toma de la rama fotos-ia (ia-png/<SKU>.png), las baja a 512 px (de sobra para
# la ficha a 3x) y las comprime con pngquant conservando la transparencia.
# Lo usan ios-swift.yml y release.yml antes de "xcodegen generate". Solo en macOS (sips).
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

DEST="bravova-ios/BravoVa/Resources/Fotos"
TMP=$(mktemp -d)
git fetch --quiet --depth 1 origin fotos-ia
git archive FETCH_HEAD ia-png | tar -x -C "$TMP"

rm -rf "$DEST" && mkdir -p "$DEST"
for f in "$TMP"/ia-png/*.png; do
  sips -Z 512 "$f" --out "$DEST/$(basename "$f")" >/dev/null
done

# Compresión con pérdida leve (si pngquant no se puede instalar, quedan los PNG a 512 px)
if brew install pngquant >/dev/null 2>&1; then
  pngquant --force --skip-if-larger --ext .png --quality 70-95 --speed 3 "$DEST"/*.png || true
fi

# Control del CI: cuántas fotos entraron y cuánto pesan
echo "FOTOS_EN_APP=$(ls "$DEST" | wc -l | tr -d ' ') ($(du -sh "$DEST" | cut -f1))"
