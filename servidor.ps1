<#
  Play Music Free - sirve la carpeta apk\ en tu red WiFi para instalar y actualizar
  desde el celular y la TV. Ctrl+C para detenerlo.

  Uso:  .\servidor.ps1            (puerto 8000)
        .\servidor.ps1 -Puerto 8080
#>
param([int]$Puerto = 8000)

$apk = Join-Path $PSScriptRoot 'apk'
$ips = Get-NetIPAddress -AddressFamily IPv4 |
    Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' -and $_.PrefixOrigin -ne 'WellKnown' } |
    Select-Object -ExpandProperty IPAddress

# Pone al lado de cada enlace la version real de su APK (para ver si hay algo que actualizar)
$aapt = Get-ChildItem (Join-Path $env:LOCALAPPDATA 'Android\Sdk\build-tools') -Recurse -Filter aapt.exe -ErrorAction SilentlyContinue |
    Sort-Object FullName | Select-Object -Last 1
if ($aapt) {
    $indice = Join-Path $apk 'index.html'
    $html = Get-Content $indice -Raw -Encoding UTF8
    foreach ($f in Get-ChildItem $apk -Filter *.apk) {
        $info = & $aapt.FullName dump badging $f.FullName | Select-Object -First 1
        if ($info -match "versionCode='(\d+)' versionName='([^']*)'") {
            $v = "Versión $($Matches[2]) ($($Matches[1]))"
            $html = $html -replace "(data-apk=""$([regex]::Escape($f.Name))"">)[^<]*", "`$1$v"
        }
    }
    Set-Content $indice $html -Encoding UTF8
}

Write-Host 'Abre en el celular o la TV (misma red WiFi):' -ForegroundColor Green
$ips | ForEach-Object { Write-Host "  http://${_}:$Puerto" }
python -m http.server $Puerto --bind 0.0.0.0 --directory $apk
