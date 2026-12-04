<#
  Play Music Free - actualiza y recompila los dos APK (celular y TV).

  Uso (desde esta carpeta):
    .\actualizar.ps1              # actualiza celular y TV
    .\actualizar.ps1 -Solo celular
    .\actualizar.ps1 -Solo tv
    .\actualizar.ps1 -SinActualizar   # solo recompila, sin bajar cambios de GitHub

  Que hace:
    1. Guarda tus cambios locales (commit) en cada repo.
    2. Baja lo nuevo de NewPipe / SmartTube (donde YouTube arregla sus extractores).
    3. Reaplica tus cambios encima (rebase). Si hay conflicto, aborta y te avisa sin romper nada.
    4. Compila y copia los APK a la carpeta apk\.
#>
param(
    [ValidateSet('todo', 'celular', 'tv')] [string]$Solo = 'todo',
    [switch]$SinActualizar
)

$ErrorActionPreference = 'Stop'
$raiz = $PSScriptRoot
$apk  = Join-Path $raiz 'apk'
New-Item -ItemType Directory -Force $apk | Out-Null

$env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$jdk21 = Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory -Filter 'jdk-21*' -ErrorAction SilentlyContinue | Select-Object -First 1
$jdk17 = Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory -Filter 'jdk-17*' -ErrorAction SilentlyContinue | Select-Object -First 1

function Git-Local {
    # git sin que un mensaje en stderr cuente como error de PowerShell
    $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    $out = & git @args 2>&1
    $code = $LASTEXITCODE
    $ErrorActionPreference = $old
    return [pscustomobject]@{ Code = $code; Out = ($out -join "`n") }
}

function Actualizar-Repo([string]$ruta, [string]$nombre) {
    Push-Location $ruta
    try {
        Write-Host "== [$nombre] guardando cambios locales" -ForegroundColor Cyan
        $null = Git-Local add -A
        $st = Git-Local status --porcelain
        if ($st.Out.Trim()) {
            $null = Git-Local -c user.name=youtube_free -c user.email=local@youtube-free commit -m "youtube_free: cambios locales"
        }

        if ((Git-Local rev-parse --is-shallow-repository).Out.Trim() -eq 'true') {
            Write-Host "== [$nombre] completando historial (solo la primera vez)" -ForegroundColor Cyan
            $null = Git-Local fetch --unshallow
        }

        Write-Host "== [$nombre] bajando novedades" -ForegroundColor Cyan
        $f = Git-Local fetch origin
        if ($f.Code -ne 0) { throw "No se pudo bajar de GitHub: $($f.Out)" }

        $rama = (Git-Local symbolic-ref --short refs/remotes/origin/HEAD).Out.Trim() -replace '^origin/', ''
        if (-not $rama) { $rama = (Git-Local rev-parse --abbrev-ref HEAD).Out.Trim() }

        $r = Git-Local -c user.name=youtube_free -c user.email=local@youtube-free rebase "origin/$rama"
        if ($r.Code -ne 0) {
            $null = Git-Local rebase --abort
            throw "Conflicto al reaplicar tus cambios sobre origin/$rama en $nombre. No se toco nada. Detalle:`n$($r.Out)"
        }
        Write-Host "== [$nombre] al dia con origin/$rama" -ForegroundColor Green

        if (Test-Path '.gitmodules') {
            Write-Host "== [$nombre] actualizando submodulos (extractor de YouTube)" -ForegroundColor Cyan
            $null = Git-Local submodule update --init --recursive --remote --depth 1
        }
    }
    finally { Pop-Location }
}

function Compilar([string]$ruta, [string]$jdk, [string[]]$tareas, [string]$nombre) {
    if (-not $jdk) { throw "Falta el JDK necesario para $nombre" }
    Write-Host "== [$nombre] compilando (puede tardar varios minutos)" -ForegroundColor Cyan
    Push-Location $ruta
    try {
        $env:JAVA_HOME = $jdk
        $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
        & .\gradlew.bat @tareas --console=plain 2>&1 | Where-Object { $_ -match 'BUILD|^e:|error:|FAILED|What went wrong' }
        $code = $LASTEXITCODE
        $ErrorActionPreference = $old
        if ($code -ne 0) { throw "Fallo la compilacion de $nombre" }
    }
    finally { Pop-Location }
}

$resumen = @()

if ($Solo -in 'todo', 'celular') {
    $np = Join-Path $raiz 'newpipe'
    if (-not $SinActualizar) { Actualizar-Repo $np 'celular/NewPipe' }
    Compilar $np $jdk21.FullName @('assembleDebug') 'celular/NewPipe'
    Copy-Item (Join-Path $np 'app\build\outputs\apk\debug\app-debug.apk') (Join-Path $apk 'play_music_free.apk') -Force
    $resumen += 'apk\play_music_free.apk (celular)'
}

if ($Solo -eq 'tv') { # SmartTube ya no se usa: la TV usa la app del celular
    $st = Join-Path $raiz 'smarttube'
    if (-not $SinActualizar) { Actualizar-Repo $st 'tv/SmartTube' }
    Compilar $st $jdk17.FullName @(':smarttubetv:assembleStstableDebug') 'tv/SmartTube'
    $salida = Get-ChildItem (Join-Path $st 'smarttubetv\build\outputs\apk\ststable\debug') -Filter '*universal.apk' |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    Copy-Item $salida.FullName (Join-Path $apk 'play_music_free_tv.apk') -Force
    $resumen += 'apk\play_music_free_tv.apk (TV)'
}

Write-Host ''
Write-Host 'Listo. APK generados:' -ForegroundColor Green
$resumen | ForEach-Object { Write-Host "  $raiz\$_" }
Write-Host 'Instalar en el celular:  adb install -r apk\play_music_free.apk'
