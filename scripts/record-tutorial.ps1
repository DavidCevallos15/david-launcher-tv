<#
.SYNOPSIS
  Graba un tutorial completo de David Launcher TV directamente desde el TV (ADB por Wi-Fi). Versión Windows.

.DESCRIPTION
  Recorrido grabado, con capítulos para YouTube:
    instalación -> guía de primer arranque (5 pasos) -> launcher predeterminado -> inicio, ocultar menú,
    mantener OK, Todas las apps, Fondos, Personalizar -> (opcional) demo libre de TV Remote / iPhone.

  Requisitos en el PC:
    - Android SDK Platform-Tools (adb.exe). https://developer.android.com/tools/releases/platform-tools
    - ffmpeg (opcional, para unir los segmentos):  winget install Gyan.FFmpeg
  En el TV: Opciones de desarrollador -> Depuración (USB/red) activada; misma Wi-Fi que el PC.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\record-tutorial.ps1 -TvHost 192.168.1.50 -DesdeCero

.EXAMPLE
  .\scripts\record-tutorial.ps1 -TvHost 192.168.1.50 -DesdeCero -Instalar adb -SetHome -DemoLibre -Ritmo 1.3
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$TvHost,
    # Desinstala la app si ya está (BORRA fondos y ajustes del launcher; pide confirmación).
    [switch]$DesdeCero,
    # manual: tú instalas con Downloader (davidcevallos.me/tv) mientras graba. adb: descarga, verifica e instala.
    [ValidateSet('manual', 'adb')][string]$Instalar = 'manual',
    [string]$Apk = '',
    # input text de Android no admite tildes ni ñ.
    [ValidatePattern('^[A-Za-z0-9 ]{1,24}$')][string]$Nombre = 'David',
    [switch]$SetHome,
    [switch]$DemoLibre,
    [double]$Ritmo = 0.9,
    [string]$Salida = '',
    # Ruta a adb.exe si no está en el PATH (ej. C:\platform-tools\adb.exe).
    [string]$AdbPath = 'adb'
)

# Continue: en PowerShell 5.1 el stderr de adb.exe lanzaría excepciones aun redirigido; los fallos se comprueban a mano.
$ErrorActionPreference = 'Continue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Pkg = 'dev.davidcevallos.launchertv'
$ReleaseBase = 'https://github.com/DavidCevallos15/david-launcher-tv/releases/latest/download'
$RemoteDir = '/sdcard/dltv-tutorial'

function Die([string]$msg) { Write-Host "X $msg" -ForegroundColor Red; exit 1 }
function Log([string]$msg) { Write-Host "> $msg" -ForegroundColor Cyan }

if ($TvHost -notmatch ':') { $TvHost = "${TvHost}:5555" }

# ---------- adb ----------
if (-not (Get-Command $AdbPath -ErrorAction SilentlyContinue)) {
    foreach ($c in @('.\adb.exe', '.\platform-tools\adb.exe', "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe", 'C:\platform-tools\adb.exe')) {
        if (Test-Path $c) { $AdbPath = (Resolve-Path $c).Path; break }
    }
}
if (-not (Get-Command $AdbPath -ErrorAction SilentlyContinue)) {
    Die "No encuentro adb.exe. Descarga Platform-Tools y pasa -AdbPath C:\ruta\adb.exe"
}
$Ffmpeg = Get-Command ffmpeg -ErrorAction SilentlyContinue

function Tv { & $AdbPath -s $TvHost @args 2>$null }
function ShTv { & $AdbPath -s $TvHost shell @args 2>$null }
function Key([string]$k) { ShTv input keyevent $k | Out-Null; Start-Sleep -Milliseconds ([int]($Ritmo * 1000)) }
function Keys([string]$k, [int]$n) { for ($i = 0; $i -lt $n; $i++) { Key $k } }
function LongPress([string]$k) { ShTv input keyevent --longpress $k | Out-Null; Start-Sleep -Milliseconds ([int]($Ritmo * 1000)) }
function Hold([double]$s) { Start-Sleep -Milliseconds ([int]($s * 1000)) }
function Installed { [bool]((ShTv pm path $Pkg) -match '^package:') }
function ImeShown { [bool]((ShTv dumpsys input_method) -match 'mInputShown=true') }

# ---------- Salida y capítulos ----------
if (-not $Salida) { $Salida = Join-Path ([Environment]::GetFolderPath('MyVideos')) ("david-launcher-tutorial-" + (Get-Date -Format 'yyyyMMdd-HHmm')) }
$SegDir = Join-Path $Salida 'segmentos'
New-Item -ItemType Directory -Force -Path $SegDir | Out-Null
$Chapters = Join-Path $Salida 'capitulos.txt'
$StopFlag = Join-Path $Salida '.stop'
Set-Content -Path $Chapters -Value $null -Encoding UTF8
Remove-Item $StopFlag -ErrorAction SilentlyContinue

$script:RecStart = $null
function Chapter([string]$title) {
    $t = if ((Get-Item $Chapters).Length -le 3) { 0 } else { [int]((Get-Date) - $script:RecStart).TotalSeconds }  # primer capítulo = 00:00
    $line = '{0:00}:{1:00} {2}' -f [math]::Floor($t / 60), ($t % 60), $title
    Write-Host $line -ForegroundColor Yellow
    Add-Content -Path $Chapters -Value $line -Encoding UTF8
}

# ---------- Grabación por segmentos (screenrecord corta a los 180 s) ----------
$script:RecJob = $null
function Start-Recording {
    ShTv mkdir -p $RemoteDir | Out-Null
    $script:RecJob = Start-Job -ArgumentList $AdbPath, $TvHost, $RemoteDir, $StopFlag -ScriptBlock {
        param($adb, $tvHost, $remoteDir, $stopFlag)
        $n = 0
        while (-not (Test-Path $stopFlag)) {
            # --size 1920x1080: algunos paneles 4K reportan 3840x2160 y el codificador falla a esa resolución.
            & $adb -s $tvHost shell screenrecord --time-limit 170 --bit-rate 16000000 --size 1920x1080 ("$remoteDir/seg_{0:000}.mp4" -f $n) 2>$null | Out-Null
            $n++
        }
    }
    $script:RecStart = Get-Date
    Start-Sleep -Seconds 1
}
function Stop-Recording {
    if (-not $script:RecJob) { return }
    New-Item -ItemType File -Force -Path $StopFlag | Out-Null
    ShTv pkill -INT screenrecord | Out-Null   # SIGINT cierra el MP4 correctamente
    Wait-Job $script:RecJob -Timeout 20 | Out-Null
    Remove-Job $script:RecJob -Force -ErrorAction SilentlyContinue
    $script:RecJob = $null
    Start-Sleep -Seconds 2
}

try {
    # ---------- Preparación ----------
    Log "Conectando a $TvHost..."
    & $AdbPath connect $TvHost | Out-Null
    $state = (& $AdbPath -s $TvHost get-state 2>$null)
    if ($state -ne 'device') { Die "El TV no está listo ('$state'). Acepta la autorización en la pantalla del TV y revisa IP/puerto." }

    $model = (ShTv getprop ro.product.model)
    $android = (ShTv getprop ro.build.version.release)
    Log "TV: $model · Android $android"

    Log 'Probando screenrecord (2 s)...'
    ShTv screenrecord --time-limit 2 --size 1920x1080 /sdcard/dltv-probe.mp4 | Out-Null
    $probe = 0; [int]::TryParse(((ShTv stat -c %s /sdcard/dltv-probe.mp4) | Out-String).Trim(), [ref]$probe) | Out-Null
    ShTv rm -f /sdcard/dltv-probe.mp4 | Out-Null
    if ($probe -le 0) { Die 'Este TV no permite screenrecord por ADB. Alternativa: capturadora HDMI + OBS.' }

    $prevHome = ((ShTv cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME) | Select-Object -Last 1)
    if ($prevHome) { $prevHome = $prevHome.Trim() }
    Set-Content -Path (Join-Path $Salida 'home-previo.txt') -Value $prevHome
    Log "Inicio actual: $prevHome (guardado en home-previo.txt)"

    if (Installed) {
        if (-not $DesdeCero) { Die 'La app ya está instalada. Para grabar desde 0 usa -DesdeCero (borra fondos y ajustes).' }
        Write-Host ''
        Write-Host "!  -DesdeCero DESINSTALA $Pkg en el TV: se pierden tus fondos subidos, secciones y ajustes." -ForegroundColor Yellow
        $confirm = Read-Host '   Escribe BORRAR para continuar'
        if ($confirm -cne 'BORRAR') { Die 'Cancelado; no se tocó nada.' }
        Tv uninstall $Pkg | Out-Null
        Log 'App desinstalada.'
    }

    if ($Instalar -eq 'adb' -and -not $Apk) {
        $Apk = Join-Path $Salida 'david-launcher-tv.apk'
        Log 'Descargando la última versión...'
        Invoke-WebRequest -UseBasicParsing -Uri "$ReleaseBase/david-launcher-tv.apk" -OutFile $Apk -ErrorAction Stop
        try {
            $sums = (Invoke-WebRequest -UseBasicParsing -Uri "$ReleaseBase/SHA256SUMS.txt" -ErrorAction Stop).Content
            if ($sums -is [byte[]]) { $sums = [Text.Encoding]::UTF8.GetString($sums) }
            $expected = (($sums -split "`n") | Where-Object { $_ -match 'david-launcher-tv\.apk' } | ForEach-Object { ($_ -split '\s+')[0] }) | Select-Object -First 1
            $actual = (Get-FileHash -Algorithm SHA256 $Apk).Hash.ToLower()
            if (-not $expected -or $expected.ToLower() -ne $actual) { Die 'SHA-256 no coincide con SHA256SUMS.txt; no se instala.' }
            Log 'SHA-256 verificado.'
        } catch {
            Log 'Sin SHA256SUMS.txt en la versión; se instala sin verificar.'
        }
    }
    if ($Instalar -eq 'adb' -and -not (Test-Path $Apk)) { Die "No existe el APK: $Apk" }

    ShTv settings put system screen_off_timeout 1800000 | Out-Null
    Key KEYCODE_WAKEUP
    Key KEYCODE_HOME

    Write-Host ''
    Read-Host 'Todo listo. Deja el TV en la pantalla de inicio y pulsa Enter para empezar a grabar' | Out-Null

    # ---------- Grabación ----------
    Start-Recording
    Chapter 'Intro'
    Hold 4

    Chapter 'Instalación'
    if ($Instalar -eq 'manual') {
        Write-Host ''
        Write-Host '   * GRABANDO. Instala ahora con tu control: Downloader -> davidcevallos.me/tv -> Instalar.' -ForegroundColor Green
        Write-Host "     (Si el TV lo pide, permite 'Instalar apps desconocidas' para Downloader.)"
        Write-Host '     Sigo solo cuando detecte la app instalada (máx. 15 min).'
        $ok = $false
        for ($i = 0; $i -lt 450; $i++) { if (Installed) { $ok = $true; break }; Start-Sleep -Seconds 2 }
        if (-not $ok) { Die 'No se detectó la instalación en 15 min.' }
        Hold 3
    } else {
        Tv install -r $Apk | Out-Null
    }
    Log 'App instalada.'

    Chapter 'Primer arranque: guía de 5 pasos'
    ShTv am start -n "$Pkg/.MainActivity" | Out-Null
    Hold 6                                     # la guía se abre sola en el primer arranque

    # Paso 1: nombre del saludo (foco inicial en "Siguiente"; ▲ sube a "Tu nombre")
    Key KEYCODE_DPAD_UP
    Key KEYCODE_DPAD_CENTER
    Hold 2
    ShTv input text ($Nombre -replace ' ', '%s') | Out-Null
    Hold 2
    if (ImeShown) { Key KEYCODE_BACK }          # cierra el teclado sin cancelar el diálogo
    Key KEYCODE_DPAD_DOWN                       # baja a los botones del diálogo
    Keys KEYCODE_DPAD_RIGHT 3                   # "Guardar" es el botón de la derecha
    Key KEYCODE_DPAD_CENTER
    Hold 3
    for ($s = 1; $s -le 4; $s++) { Key KEYCODE_DPAD_CENTER; Hold 4 }   # el foco vuelve siempre a "Siguiente"

    Chapter 'Launcher predeterminado'
    Key KEYCODE_DPAD_UP                         # "Establecer como predeterminado" está encima de "Listo"
    Key KEYCODE_DPAD_CENTER
    Hold 8
    Key KEYCODE_BACK
    Hold 2
    if ($SetHome) {
        $r = ShTv cmd package set-home-activity "$Pkg/.MainActivity"
        if ($LASTEXITCODE -ne 0) { Log "El firmware no permitió set-home-activity: $r" }
    }
    Key KEYCODE_DPAD_CENTER                     # "Listo"
    Hold 4
    if ($SetHome) { Key KEYCODE_HOME; Hold 4 }

    Chapter 'Pantalla de inicio'
    ShTv am start -n "$Pkg/.MainActivity" | Out-Null
    Hold 5
    Keys KEYCODE_DPAD_RIGHT 3
    Keys KEYCODE_DPAD_LEFT 3

    Chapter 'Ocultar el menú: fondo y widgets'
    Key KEYCODE_DPAD_UP
    Hold 7
    Key KEYCODE_DPAD_DOWN
    Hold 2

    Chapter 'Mover o quitar una app (mantener OK)'
    LongPress KEYCODE_DPAD_CENTER
    Hold 4
    Key KEYCODE_BACK
    Hold 2

    Chapter 'Todas las apps'
    Keys KEYCODE_DPAD_DOWN 8                    # la fila Sistema es la última
    Keys KEYCODE_DPAD_LEFT 4                    # primer botón: Apps
    Key KEYCODE_DPAD_CENTER
    Hold 3
    Keys KEYCODE_DPAD_RIGHT 3
    Key KEYCODE_DPAD_DOWN
    Hold 2
    Key KEYCODE_BACK
    Hold 2

    Chapter 'Fondos'
    Keys KEYCODE_DPAD_DOWN 8
    Keys KEYCODE_DPAD_LEFT 4
    Key KEYCODE_DPAD_RIGHT                      # segundo botón: Fondos
    Key KEYCODE_DPAD_CENTER
    Hold 3
    for ($s = 1; $s -le 3; $s++) { Key KEYCODE_DPAD_RIGHT; Hold 3 }
    Key KEYCODE_DPAD_CENTER                     # aplica el fondo elegido
    Hold 3
    ShTv am start -n "$Pkg/.MainActivity" | Out-Null
    Hold 2
    Keys KEYCODE_DPAD_UP 9                      # sube a la primera fila y oculta el menú para lucir el fondo
    Hold 7
    Key KEYCODE_DPAD_DOWN
    Hold 2

    Chapter 'Personalizar'
    Key KEYCODE_MENU
    Hold 3
    Keys KEYCODE_DPAD_DOWN 28
    Hold 2
    Key KEYCODE_BACK
    Hold 3

    if ($DemoLibre) {
        Chapter 'Control desde el celular (TV Remote / iPhone)'
        Write-Host ''
        Read-Host '   * GRABANDO. Muestra TV Remote o el control web del iPhone. Enter para terminar' | Out-Null
    }

    Chapter 'Cierre'
    Key KEYCODE_HOME
    Hold 5
}
finally {
    Stop-Recording
    Remove-Item $StopFlag -ErrorAction SilentlyContinue
}
Log 'Grabación detenida.'

# ---------- Recuperar y unir ----------
Log 'Descargando segmentos del TV...'
Tv pull "$RemoteDir/." $SegDir | Out-Null
ShTv rm -rf $RemoteDir | Out-Null

$segs = Get-ChildItem -Path $SegDir -Filter 'seg_*.mp4' | Where-Object { $_.Length -gt 0 } | Sort-Object Name
if (-not $segs) { Die 'No se recuperó ningún segmento.' }

$final = Join-Path $Salida 'tutorial.mp4'
if ($Ffmpeg) {
    $list = Join-Path $SegDir 'lista.txt'
    $segs | ForEach-Object { "file '$($_.FullName -replace '\\', '/')'" } | Set-Content -Path $list -Encoding ASCII
    & $Ffmpeg.Source -loglevel error -y -f concat -safe 0 -i $list -c copy $final
    if ($LASTEXITCODE -ne 0) { Log "ffmpeg no pudo unir los segmentos; quedan en orden en $SegDir"; $final = $SegDir }
} elseif ($segs.Count -eq 1) {
    Copy-Item $segs[0].FullName $final
} else {
    Log "Sin ffmpeg: une los $($segs.Count) segmentos en tu editor (están en orden en $SegDir) o instala ffmpeg: winget install Gyan.FFmpeg"
    $final = $SegDir
}

# Si el inicio previo era este launcher y la desinstalación lo reseteó, lo dejamos como estaba.
if ($prevHome -like "$Pkg/*" -and -not $SetHome) {
    ShTv cmd package set-home-activity $prevHome | Out-Null
    Log "Inicio predeterminado restaurado a $prevHome."
}

Write-Host ''
Log "Video:     $final"
Log "Capítulos: $Chapters (pégalos en la descripción de YouTube)"
