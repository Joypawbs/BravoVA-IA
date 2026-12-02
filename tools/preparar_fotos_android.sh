#!/bin/bash
# Versión Android de preparar_fotos.sh: mete las fotos de estudio dentro del APK para que se
# vean sin conexión desde el primer arranque. Las toma de la rama fotos-ia (ia-png/<SKU>.png),
# las baja a 512 px y las comprime con pngquant conservando la transparencia.
# Quedan en bravova-android/app/build/fotos/fotos/<SKU>.png (assets "fotos/…" del APK).
# Lo usan android.yml y release.yml antes de compilar. Linux (ImageMagick y pngquant por apt).
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

DEST="bravova-android/app/build/fotos/fotos"
TMP=$(mktemp -d)
git fetch --quiet --depth 1 origin fotos-ia
git archive FETCH_HEAD ia-png | tar -x -C "$TMP"

command -v convert >/dev/null || sudo apt-get install -y -qq imagemagick >/dev/null
sudo apt-get install -y -qq pngquant >/dev/null 2>&1 || true

rm -rf "$DEST" && mkdir -p "$DEST"
for f in "$TMP"/ia-png/*.png; do
  convert "$f" -resize '512x512>' "$DEST/$(basename "$f")"
done

# Compresión con pérdida leve (si pngquant no está, quedan los PNG a 512 px)
if command -v pngquant >/dev/null; then
  pngquant --force --skip-if-larger --ext .png --quality 70-95 --speed 3 "$DEST"/*.png || true
fi

# Control del CI: cuántas fotos entraron y cuánto pesan
echo "FOTOS_EN_APP=$(ls "$DEST" | wc -l | tr -d ' ') ($(du -sh "$DEST" | cut -f1))"
