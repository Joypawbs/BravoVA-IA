#!/bin/bash
# Capturas de la app de Android en el emulador del CI (android.yml). Abre cada pantalla con los
# argumentos de captura de MainActivity (--es tab …, --es abrir …, --es bravia …) y guarda un PNG.
# Al final dice de dónde salió la respuesta de Bravo IA (BRAVIA_FUENTE=gemini|local|partial).
# El emulador del CI a veces corta la conexión con adb ("error: closed"): cada orden espera al
# dispositivo y se reintenta, y una captura que falla no detiene las demás.
set -uo pipefail
cd "$(git rev-parse --show-toplevel)"

APP=com.aistudio.bravova.rdshop
ACT="$APP/com.aistudio.bravova.MainActivity"
OUT=capturas-android
mkdir -p "$OUT"

# reintentar <orden adb…>: hasta 3 veces, esperando al dispositivo entre intentos
reintentar() {
  for _ in 1 2 3; do
    adb wait-for-device
    "$@" && return 0
    sleep 5
  done
  return 1
}

reintentar adb install -r bravova-android/app/build/outputs/apk/debug/app-debug.apk || exit 1

# capturar <nombre> <segundos> <argumentos de am start>
capturar() {
  local nombre=$1 espera=$2; shift 2
  reintentar adb shell am force-stop "$APP"
  reintentar adb shell "am start -n $ACT $*" >/dev/null
  sleep "$espera"
  if reintentar adb exec-out screencap -p > "$OUT/$nombre.png"; then echo "captura: $nombre"; else echo "sin captura: $nombre"; fi
}

# El primer arranque arma cachés: se descarta
reintentar adb shell am start -n "$ACT" --es tab home >/dev/null; sleep 25

capturar inicio 10 --es tab home
capturar catalogo 8 --es tab catalog
capturar bravisima 8 --es tab bravisima
capturar cuenta 8 --es tab account
capturar producto 10 --es tab home --es abrir producto --es sku BRV-27614
capturar carrito 10 --es tab home --es abrir carrito --es sku BRV-27614
adb logcat -c
capturar bravia 25 --es tab bravia --es bravia "'Como hago un sancocho para 8 personas'"
adb logcat -d | grep -o "BRAVIA_FUENTE=[a-z]*" | head -1 || echo "BRAVIA_FUENTE=sin respuesta"

# Bienvenida: datos de la app borrados, como la primera vez
reintentar adb shell pm clear "$APP" >/dev/null
reintentar adb shell am start -n "$ACT" >/dev/null; sleep 15
reintentar adb exec-out screencap -p > "$OUT/bienvenida.png" && echo "captura: bienvenida"

# BravDev: cada pestaña, la ficha de un producto y el candado (la versión de prueba abre sin
# candado con --es tab, igual que el simulador en iOS; --ez bloqueo true lo muestra)
DEV=com.aistudio.bravova.dev
DEVACT="$DEV/.DevActivity"
reintentar adb install -r bravova-android/bravdev/build/outputs/apk/debug/bravdev-debug.apk || exit 1
capturar_dev() {
  local nombre=$1; shift
  reintentar adb shell am force-stop "$DEV"
  reintentar adb shell "am start -n $DEVACT $*" >/dev/null
  sleep 8
  if reintentar adb exec-out screencap -p > "$OUT/bravdev-$nombre.png"; then echo "captura: bravdev-$nombre"; else echo "sin captura: bravdev-$nombre"; fi
}
capturar_dev productos --es tab productos
capturar_dev tienda --es tab aviso
capturar_dev publicar --es tab publicar
capturar_dev ajustes --es tab ajustes
capturar_dev ficha --es tab productos --es sku BRV-2441
capturar_dev candado --es tab productos --ez bloqueo true

# Bien si salió al menos la de Inicio
[ -s "$OUT/inicio.png" ]
