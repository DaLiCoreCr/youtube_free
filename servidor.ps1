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

Write-Host 'Abre en el celular o la TV (misma red WiFi):' -ForegroundColor Green
$ips | ForEach-Object { Write-Host "  http://${_}:$Puerto" }
python -m http.server $Puerto --bind 0.0.0.0 --directory $apk
