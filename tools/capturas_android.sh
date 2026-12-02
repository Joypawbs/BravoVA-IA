#!/bin/bash
# Capturas de la app de Android en el emulador del CI (android.yml). Abre cada pestaña con los
# argumentos de captura de MainActivity (--es tab …, --es abrir …, --es bravia …) y guarda un PNG.
# Al final dice de dónde salió la respuesta de Brav IA (BRAVIA_FUENTE=gemini|local|partial).
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"

APP=com.aistudio.bravova.rdshop
ACT="$APP/com.aistudio.bravova.MainActivity"
OUT=capturas-android
mkdir -p "$OUT"

adb install -r bravova-android/app/build/outputs/apk/debug/app-debug.apk

# capturar <nombre> <segundos> <argumentos de am start>
capturar() {
  local nombre=$1 espera=$2; shift 2
  adb shell am force-stop "$APP"
  adb shell "am start -W -n $ACT $*" >/dev/null
  sleep "$espera"
  adb exec-out screencap -p > "$OUT/$nombre.png"
  echo "captura: $nombre"
}

# El primer arranque arma cachés: se descarta
adb shell am start -W -n "$ACT" --es tab home >/dev/null; sleep 15

capturar inicio 8 --es tab home
capturar catalogo 8 --es tab catalog
capturar bravisima 8 --es tab bravisima
capturar cuenta 8 --es tab account
capturar producto 8 --es tab home --es abrir producto --es sku BRV-001
capturar carrito 8 --es tab home --es abrir carrito --es sku BRV-001
adb logcat -c
capturar bravia 25 --es tab bravia --es bravia "'Como hago un sancocho para 8 personas'"
adb logcat -d | grep -o "BRAVIA_FUENTE=[a-z]*" | head -1 || echo "BRAVIA_FUENTE=sin respuesta"

# Bienvenida: datos de la app borrados, como la primera vez
adb shell pm clear "$APP" >/dev/null
adb shell am start -W -n "$ACT" >/dev/null; sleep 12
adb exec-out screencap -p > "$OUT/bienvenida.png"
echo "captura: bienvenida"
