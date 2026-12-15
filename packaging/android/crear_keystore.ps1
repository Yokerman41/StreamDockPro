<#
.SYNOPSIS
    Genera el Keystore de producción (RSA 4096-bit, PKCS12, validez ~27 años) fuera del repositorio Git
    y crea app/keystore.properties (ignorado por .gitignore) para firmar StreamDockPro.apk y .aab.

.EXAMPLE
    .\packaging\android\crear_keystore.ps1
    .\packaging\android\crear_keystore.ps1 -StorePassword "TuClaveSegura123!" -CommonName "Yokerman"
#>
[CmdletBinding()]
param(
    [string]$KeyDir = (Join-Path $env:USERPROFILE "StreamDockPro-Keys"),
    [string]$KeyFileName = "streamdockpro-release.jks",
    [string]$KeyAlias = "streamdockpro",
    [string]$StorePassword = "",
    [string]$CommonName = "Yokerman",
    [string]$Organization = "StreamDockPro",
    [string]$Country = "ES",
    [switch]$Force
)

$ErrorActionPreference = "Stop"

$RootDir = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$PropsFile = Join-Path $RootDir "app\keystore.properties"
$KeystorePath = Join-Path $KeyDir $KeyFileName

function Find-JavaBin([string]$ExeName) {
    $candidates = @(@(
        $(if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin\$ExeName" }),
        "C:\Program Files\Android\Android Studio\jbr\bin\$ExeName",
        (Join-Path $env:LOCALAPPDATA "Programs\Android Studio\jbr\bin\$ExeName")
    ) | Where-Object { $_ -and (Test-Path $_) })
    if ($candidates.Count -gt 0) { return $candidates[0] }
    $cmd = Get-Command $ExeName -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    return $null
}

$Keytool = Find-JavaBin "keytool.exe"
if (-not $Keytool) {
    throw "No se encontró keytool.exe. Instala Android Studio o un JDK 17+."
}

New-Item -ItemType Directory -Force -Path $KeyDir | Out-Null

if ((Test-Path $KeystorePath) -and -not $Force) {
    Write-Host "[i] Ya existe un keystore en: $KeystorePath (usa -Force solo si realmente deseas reemplazarlo)." -ForegroundColor Yellow
    if (-not (Test-Path $PropsFile)) {
        Write-Host "[!] Falta app\keystore.properties. Pasa -StorePassword para regenerar solo app\keystore.properties." -ForegroundColor Yellow
    }
    exit 0
}

if ([string]::IsNullOrWhiteSpace($StorePassword)) {
    # Generar contraseña criptográficamente segura (28 caracteres alfanuméricos)
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $bytes = New-Object byte[] 28
    $rng.GetBytes($bytes)
    $chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    $StorePassword = -join ($bytes | ForEach-Object { $chars[$_ % $chars.Length] })
    $rng.Dispose()
}

if (Test-Path $KeystorePath) { Remove-Item -Force $KeystorePath }

Write-Host "Generando keystore de producción RSA 4096-bit en: $KeystorePath" -ForegroundColor Cyan
& $Keytool -genkeypair -v `
    -keystore $KeystorePath `
    -storetype PKCS12 `
    -alias $KeyAlias `
    -keyalg RSA `
    -keysize 4096 `
    -validity 10000 `
    -storepass $StorePassword `
    -keypass $StorePassword `
    -dname "CN=$CommonName, O=$Organization, C=$Country"

if ($LASTEXITCODE -ne 0) { throw "keytool falló al generar el keystore." }

# Escribir app/keystore.properties (escapando '\' como '/' para Java Properties)
$escapedPath = $KeystorePath.Replace('\', '/')
$propsContent = @"
# NO SUBIR A GIT (protegido por .gitignore)
storeFile=$escapedPath
storePassword=$StorePassword
keyAlias=$KeyAlias
keyPassword=$StorePassword
"@
[System.IO.File]::WriteAllText($PropsFile, $propsContent, (New-Object System.Text.UTF8Encoding($false)))

# Guardar copia de referencia privada + Base64 para GitHub Secrets FUERA del repositorio
$b64Path = Join-Path $KeyDir "ANDROID_KEYSTORE_BASE64.txt"
$b64 = [Convert]::ToBase64String([System.IO.File]::ReadAllBytes($KeystorePath))
[System.IO.File]::WriteAllText($b64Path, $b64, (New-Object System.Text.UTF8Encoding($false)))

$backupInfo = Join-Path $KeyDir "RESPALDO_IMPORTANTE.txt"
$fingerprint = (& $Keytool -list -v -keystore $KeystorePath -storepass $StorePassword -alias $KeyAlias | Select-String "SHA256:") -join "`n"
$infoText = @"
RESPALDO PRIVADO DE FIRMA ANDROID - STREAM DOCK PRO
====================================================
GUARDA ESTA CARPETA EN UN LUGAR SEGURO (Nube privada / USB / Gestor de contraseñas).
NUNCA la subas a GitHub.

Archivo Keystore : $KeystorePath
Alias            : $KeyAlias
Password         : $StorePassword
Base64 (GitHub)  : $b64Path

Huella del certificado:
$fingerprint
"@
[System.IO.File]::WriteAllText($backupInfo, $infoText, (New-Object System.Text.UTF8Encoding($false)))

Write-Host "`n[OK] Keystore de producción generado correctamente:" -ForegroundColor Green
Write-Host "  - Keystore : $KeystorePath" -ForegroundColor Green
Write-Host "  - Config   : $PropsFile (ignorado por .gitignore)" -ForegroundColor Green
Write-Host "  - Respaldo : $backupInfo" -ForegroundColor Green
Write-Host "  - $fingerprint" -ForegroundColor Cyan
