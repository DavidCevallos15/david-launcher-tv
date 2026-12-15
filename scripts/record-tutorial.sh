#!/usr/bin/env bash
# Graba un tutorial completo de David Launcher TV directamente desde el TV (ADB por Wi-Fi).
#
# Recorrido grabado, con capítulos para YouTube:
#   instalación → primer arranque (guía de 5 pasos) → launcher predeterminado → inicio, ocultar menú,
#   mover apps, Todas las apps, Fondos, Personalizar → (opcional) demo libre de TV Remote / iPhone.
#
# Requisitos en el PC (Fedora):  sudo dnf install android-tools ffmpeg curl
# En el TV: Opciones de desarrollador → Depuración (USB/red) activada; misma red que el PC.
#
# Uso:
#   TV_HOST=192.168.1.50 ./scripts/record-tutorial.sh [opciones]
#
# Opciones:
#   --desde-cero        Desinstala la app si ya está (BORRA fondos y ajustes del launcher; pide confirmación).
#   --instalar MODO     manual (por defecto): tú instalas con Downloader (davidcevallos.me/tv) mientras graba;
#                       el script detecta la instalación y sigue solo.
#                       adb: descarga la última versión, verifica SHA-256 e instala por ADB.
#   --apk RUTA          Usa este APK en lugar de descargarlo (con --instalar adb).
#   --nombre NOMBRE     Nombre que se escribe en el saludo durante la guía (por defecto: David).
#   --set-home          Define el launcher como inicio predeterminado por ADB durante la grabación.
#   --demo-libre        Al final deja grabando para que muestres TV Remote / iPhone a mano (Enter para terminar).
#   --ritmo SEG         Pausa entre pulsaciones del D-pad (por defecto 0.9 s; súbelo para un video más pausado).
#   --salida DIR        Carpeta de salida (por defecto ~/Videos/david-launcher-tutorial-FECHA).
#   --dry-run           No toca el TV: imprime los comandos ADB que ejecutaría.
set -euo pipefail

PKG="dev.davidcevallos.launchertv"
RELEASE_BASE="https://github.com/DavidCevallos15/david-launcher-tv/releases/latest/download"
REMOTE_DIR="/sdcard/dltv-tutorial"

FROM_SCRATCH=0
INSTALL_MODE="manual"
APK=""
USER_NAME="David"
SET_HOME=0
FREE_DEMO=0
PACE="0.9"
OUT=""
DRY=0

die() { echo "✖ $*" >&2; exit 1; }
log() { echo "▸ $*"; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --desde-cero) FROM_SCRATCH=1 ;;
    --instalar) INSTALL_MODE="${2:?falta el modo}"; shift ;;
    --apk) APK="${2:?falta la ruta}"; shift ;;
    --nombre) USER_NAME="${2:?falta el nombre}"; shift ;;
    --set-home) SET_HOME=1 ;;
    --demo-libre) FREE_DEMO=1 ;;
    --ritmo) PACE="${2:?falta el valor}"; shift ;;
    --salida) OUT="${2:?falta la carpeta}"; shift ;;
    --dry-run) DRY=1 ;;
    -h|--help) sed -n '2,25p' "$0"; exit 0 ;;
    *) die "Opción desconocida: $1 (usa --help)" ;;
  esac
  shift
done

[[ "$INSTALL_MODE" == "manual" || "$INSTALL_MODE" == "adb" ]] || die "--instalar debe ser manual o adb"
[[ "$PACE" =~ ^[0-9]+([.][0-9]+)?$ ]] || die "--ritmo debe ser un número de segundos"
# `input text` de Android no admite tildes ni ñ: solo ASCII.
[[ "$USER_NAME" =~ ^[A-Za-z0-9\ ]{1,24}$ ]] || die "--nombre: solo letras sin tilde, números y espacios (máx. 24)"
: "${TV_HOST:?Define TV_HOST con la IP del TV (ej. TV_HOST=192.168.1.50)}"
[[ "$TV_HOST" == *:* ]] || TV_HOST="$TV_HOST:5555"

for bin in adb ffmpeg curl sha256sum; do
  command -v "$bin" >/dev/null || die "Falta '$bin'. En Fedora: sudo dnf install android-tools ffmpeg curl"
done

OUT="${OUT:-$HOME/Videos/david-launcher-tutorial-$(date +%Y%m%d-%H%M)}"
mkdir -p "$OUT/segmentos"
CHAPTERS="$OUT/capitulos.txt"
STOP_FLAG="$OUT/.stop"
: > "$CHAPTERS"
rm -f "$STOP_FLAG"

# ---------- ADB ----------

tv() {
  if (( DRY )); then echo "  [adb] $*" >&2; return 0; fi
  adb -s "$TV_HOST" "$@"
}
sh_tv() { tv shell "$@"; }

key() { sh_tv input keyevent "$1" >/dev/null; sleep "$PACE"; }
keys() { local k="$1" n="$2"; for ((i = 0; i < n; i++)); do key "$k"; done; }
longpress() { sh_tv input keyevent --longpress "$1" >/dev/null; sleep "$PACE"; }
pause() { sleep "$1"; }

installed() {
  (( DRY )) && return 1
  sh_tv pm path "$PKG" 2>/dev/null | grep -q '^package:'
}

ime_shown() {
  (( DRY )) && return 0
  sh_tv dumpsys input_method 2>/dev/null | grep -q 'mInputShown=true'
}

# ---------- Capítulos ----------

REC_START=0
chapter() {
  local t=$(( $(date +%s) - REC_START ))
  [[ -s "$CHAPTERS" ]] || t=0               # YouTube exige que el primer capítulo sea 00:00
  printf '%02d:%02d %s\n' $(( t / 60 )) $(( t % 60 )) "$1" | tee -a "$CHAPTERS"
}

# ---------- Grabación por segmentos (screenrecord corta a los 180 s) ----------

REC_PID=""
start_recording() {
  sh_tv mkdir -p "$REMOTE_DIR"
  (
    n=0
    while [[ ! -f "$STOP_FLAG" ]]; do
      # --size 1920x1080: algunos paneles 4K reportan 3840x2160 y el codificador falla a esa resolución.
      tv shell screenrecord --time-limit 170 --bit-rate 16000000 --size 1920x1080 \
        "$REMOTE_DIR/seg_$(printf '%03d' "$n").mp4" || true
      n=$(( n + 1 ))
      (( DRY )) && break
    done
  ) &
  REC_PID=$!
  REC_START=$(date +%s)
  sleep 1
}

stop_recording() {
  [[ -n "$REC_PID" ]] || return 0
  touch "$STOP_FLAG"
  sh_tv pkill -INT screenrecord >/dev/null 2>&1 || true   # SIGINT cierra el MP4 correctamente
  wait "$REC_PID" 2>/dev/null || true
  REC_PID=""
  sleep 2
}

cleanup() {
  stop_recording
  rm -f "$STOP_FLAG"
}
trap cleanup EXIT
trap 'echo; die "Interrumpido. Lo grabado hasta ahora sigue en el TV ($REMOTE_DIR)."' INT TERM

# ---------- Preparación ----------

log "Conectando a $TV_HOST…"
if (( ! DRY )); then
  adb connect "$TV_HOST" >/dev/null || true
  state=$(adb -s "$TV_HOST" get-state 2>/dev/null || true)
  [[ "$state" == "device" ]] || die "El TV no está listo ('${state:-sin conexión}'). Acepta la autorización en pantalla y revisa la IP/puerto."
fi

MODEL=$(sh_tv getprop ro.product.model | tr -d '\r')
ANDROID=$(sh_tv getprop ro.build.version.release | tr -d '\r')
log "TV: ${MODEL:-?} · Android ${ANDROID:-?}"

log "Probando screenrecord (2 s)…"
if (( ! DRY )); then
  sh_tv screenrecord --time-limit 2 --size 1920x1080 /sdcard/dltv-probe.mp4 >/dev/null 2>&1 || true
  probe=$(sh_tv stat -c %s /sdcard/dltv-probe.mp4 2>/dev/null | tr -d '\r' || echo 0)
  sh_tv rm -f /sdcard/dltv-probe.mp4
  [[ "${probe:-0}" -gt 0 ]] || die "Este TV no permite screenrecord por ADB. Alternativa: capturadora HDMI + OBS."
fi

PREV_HOME=$(sh_tv cmd package resolve-activity --brief -a android.intent.action.MAIN \
  -c android.intent.category.HOME 2>/dev/null | tail -1 | tr -d '\r' || true)
echo "$PREV_HOME" > "$OUT/home-previo.txt"
log "Inicio actual: ${PREV_HOME:-desconocido} (guardado en $OUT/home-previo.txt)"

if installed; then
  (( FROM_SCRATCH )) || die "La app ya está instalada. Para grabar desde 0 usa --desde-cero (borra fondos y ajustes)."
  echo
  echo "⚠  --desde-cero DESINSTALA $PKG en el TV: se pierden tus fondos subidos, secciones y ajustes."
  read -r -p "   Escribe BORRAR para continuar: " confirm
  [[ "$confirm" == "BORRAR" ]] || die "Cancelado; no se tocó nada."
  tv uninstall "$PKG" >/dev/null
  log "App desinstalada."
fi

if [[ "$INSTALL_MODE" == "adb" && -z "$APK" ]]; then
  APK="$OUT/david-launcher-tv.apk"
  log "Descargando la última versión…"
  curl -fsSL -o "$APK" "$RELEASE_BASE/david-launcher-tv.apk"
  if curl -fsSL -o "$OUT/SHA256SUMS.txt" "$RELEASE_BASE/SHA256SUMS.txt"; then
    expected=$(awk '/david-launcher-tv\.apk/ {print $1}' "$OUT/SHA256SUMS.txt")
    actual=$(sha256sum "$APK" | awk '{print $1}')
    [[ -n "$expected" && "$expected" == "$actual" ]] || die "SHA-256 no coincide con SHA256SUMS.txt; no se instala."
    log "SHA-256 verificado."
  else
    log "Sin SHA256SUMS.txt en la versión; se instala sin verificar."
  fi
fi
[[ "$INSTALL_MODE" == "manual" || -f "$APK" || $DRY -eq 1 ]] || die "No existe el APK: $APK"

sh_tv settings put system screen_off_timeout 1800000 >/dev/null 2>&1 || true
key KEYCODE_WAKEUP
key KEYCODE_HOME

echo
read -r -p "Todo listo. Pon el TV en la pantalla de inicio y pulsa Enter para empezar a grabar… " _

# ---------- Grabación ----------

start_recording
chapter "Intro"
pause 4

chapter "Instalación"
if [[ "$INSTALL_MODE" == "manual" ]]; then
  echo
  echo "   ● GRABANDO. Instala ahora con tu control: Downloader → davidcevallos.me/tv → Instalar."
  echo "     (Si el TV lo pide, permite 'Instalar apps desconocidas' para Downloader.)"
  echo "     Sigo solo cuando detecte la app instalada (máx. 15 min)."
  for ((i = 0; i < 450; i++)); do
    installed && break
    (( DRY )) && break
    sleep 2
  done
  (( DRY )) || installed || die "No se detectó la instalación en 15 min."
  pause 3
else
  tv install -r "$APK" >/dev/null
fi
log "App instalada."

chapter "Primer arranque: guía de 5 pasos"
sh_tv am start -n "$PKG/.MainActivity" >/dev/null
pause 6                                   # la guía se abre sola en el primer arranque

# Paso 1: nombre del saludo (foco inicial en "Siguiente"; ▲ sube a "Tu nombre")
key KEYCODE_DPAD_UP
key KEYCODE_DPAD_CENTER
pause 2
sh_tv input text "${USER_NAME// /%s}"
pause 2
ime_shown && key KEYCODE_BACK             # cierra el teclado sin cancelar el diálogo
key KEYCODE_DPAD_DOWN                     # baja a los botones del diálogo
keys KEYCODE_DPAD_RIGHT 3                 # "Guardar" es el botón de la derecha
key KEYCODE_DPAD_CENTER
pause 3
# Pasos 1→4: el foco vuelve siempre a "Siguiente"
for _ in 1 2 3 4; do key KEYCODE_DPAD_CENTER; pause 4; done

chapter "Launcher predeterminado"
# Paso 5: "Establecer como predeterminado" está encima de "Listo"
key KEYCODE_DPAD_UP
key KEYCODE_DPAD_CENTER
pause 8                                    # guía para TCL / ADB
key KEYCODE_BACK
pause 2
if (( SET_HOME )); then
  sh_tv cmd package set-home-activity "$PKG/.MainActivity" >/dev/null || log "El firmware no permitió set-home-activity."
fi
key KEYCODE_DPAD_CENTER                    # "Listo"
pause 4
if (( SET_HOME )); then
  key KEYCODE_HOME
  pause 4
fi

chapter "Pantalla de inicio"
sh_tv am start -n "$PKG/.MainActivity" >/dev/null
pause 5
keys KEYCODE_DPAD_RIGHT 3
keys KEYCODE_DPAD_LEFT 3

chapter "Ocultar el menú: fondo y widgets"
key KEYCODE_DPAD_UP
pause 7
key KEYCODE_DPAD_DOWN
pause 2

chapter "Mover o quitar una app (mantener OK)"
longpress KEYCODE_DPAD_CENTER
pause 4
key KEYCODE_BACK
pause 2

chapter "Todas las apps"
keys KEYCODE_DPAD_DOWN 8                   # la fila Sistema es la última
keys KEYCODE_DPAD_LEFT 4                   # primer botón: Apps
key KEYCODE_DPAD_CENTER
pause 3
keys KEYCODE_DPAD_RIGHT 3
key KEYCODE_DPAD_DOWN
pause 2
key KEYCODE_BACK
pause 2

chapter "Fondos"
keys KEYCODE_DPAD_DOWN 8
keys KEYCODE_DPAD_LEFT 4
key KEYCODE_DPAD_RIGHT                     # segundo botón: Fondos
key KEYCODE_DPAD_CENTER
pause 3
for _ in 1 2 3; do key KEYCODE_DPAD_RIGHT; pause 3; done
key KEYCODE_DPAD_CENTER                    # aplica el fondo elegido
pause 3
sh_tv am start -n "$PKG/.MainActivity" >/dev/null
pause 2
keys KEYCODE_DPAD_UP 9                     # sube a la primera fila y oculta el menú para lucir el fondo
pause 7
key KEYCODE_DPAD_DOWN
pause 2

chapter "Personalizar"
key KEYCODE_MENU
pause 3
for _ in $(seq 1 28); do key KEYCODE_DPAD_DOWN; done
pause 2
key KEYCODE_BACK
pause 3

if (( FREE_DEMO )); then
  chapter "Control desde el celular (TV Remote / iPhone)"
  echo
  read -r -p "   ● GRABANDO. Muestra TV Remote o el control web del iPhone. Enter para terminar… " _
fi

chapter "Cierre"
key KEYCODE_HOME
pause 5

stop_recording
log "Grabación detenida."

# ---------- Recuperar y unir ----------

if (( DRY )); then
  log "Dry-run terminado. Capítulos simulados en $CHAPTERS"
  exit 0
fi

log "Descargando segmentos del TV…"
tv pull "$REMOTE_DIR/." "$OUT/segmentos" >/dev/null
sh_tv rm -rf "$REMOTE_DIR"

: > "$OUT/segmentos/lista.txt"
for f in "$OUT"/segmentos/seg_*.mp4; do
  [[ -s "$f" ]] && printf "file '%s'\n" "$f" >> "$OUT/segmentos/lista.txt"
done
[[ -s "$OUT/segmentos/lista.txt" ]] || die "No se recuperó ningún segmento."

ffmpeg -loglevel error -y -f concat -safe 0 -i "$OUT/segmentos/lista.txt" -c copy "$OUT/tutorial.mp4"

# Si el inicio previo era este launcher y la desinstalación lo reseteó, lo dejamos como estaba.
if [[ "$PREV_HOME" == "$PKG/"* ]] && (( ! SET_HOME )); then
  sh_tv cmd package set-home-activity "$PREV_HOME" >/dev/null 2>&1 || true
  log "Inicio predeterminado restaurado a $PREV_HOME."
fi

echo
log "Video:     $OUT/tutorial.mp4"
log "Capítulos: $CHAPTERS (pégalos en la descripción de YouTube)"
