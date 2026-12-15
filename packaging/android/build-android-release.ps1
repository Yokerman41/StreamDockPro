<#
.SYNOPSIS
    Compila StreamDockPro Android firmado en modo Release:
      - dist\Android\StreamDockPro.apk (instalación directa / GitHub Releases / Galaxy Store)
      - dist\Android\StreamDockPro.aab (Android App Bundle para Google Play Console)
    Verifica automáticamente la firma con apksigner.
#>
[CmdletBinding()]
param(
    [switch]$SkipAab
)

$ErrorActionPreference = "Stop"

$RootDir = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$AppDir = Join-Path $RootDir "app"
$OutDir = Join-Path $RootDir "dist\Android"

# Detectar JAVA_HOME (JBR de Android Studio)
if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    foreach ($j in @("C:\Program Files\Android\Android Studio\jbr", (Join-Path $env:LOCALAPPDATA "Programs\Android Studio\jbr"))) {
        if (Test-Path (Join-Path $j "bin\java.exe")) {
            $env:JAVA_HOME = $j
            break
        }
    }
}
if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    throw "No se encontró JAVA_HOME (JDK 17+ o JBR de Android Studio)."
}
$env:PATH = "$(Join-Path $env:JAVA_HOME 'bin');$env:PATH"

# Detectar ANDROID_HOME
if (-not $env:ANDROID_HOME -or -not (Test-Path (Join-Path $env:ANDROID_HOME "platform-tools"))) {
    $sdkDefault = Join-Path $env:LOCALAPPDATA "Android\Sdk"
    if (Test-Path $sdkDefault) { $env:ANDROID_HOME = $sdkDefault }
}
if (-not $env:ANDROID_HOME) { throw "No se encontró ANDROID_HOME." }
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

$tasks = @(":app:assembleRelease")
if (-not $SkipAab) { $tasks += ":app:bundleRelease" }

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "  Stream Dock Pro Android - Compilación Release (APK+AAB) " -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

Push-Location $AppDir
try {
    & ".\gradlew.bat" @tasks
    if ($LASTEXITCODE -ne 0) { throw "Gradle falló con código $LASTEXITCODE" }
} finally {
    Pop-Location
}

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

$apkSrc = Join-Path $AppDir "app\build\outputs\apk\release\app-release.apk"
$aabSrc = Join-Path $AppDir "app\build\outputs\bundle\release\app-release.aab"
$apkDst = Join-Path $OutDir "StreamDockPro.apk"
$aabDst = Join-Path $OutDir "StreamDockPro.aab"

Copy-Item $apkSrc $apkDst -Force
Write-Host "`n[OK] APK Release: $apkDst ($([Math]::Round((Get-Item $apkDst).Length/1MB, 2)) MB)" -ForegroundColor Green

if (-not $SkipAab -and (Test-Path $aabSrc)) {
    Copy-Item $aabSrc $aabDst -Force
    Write-Host "[OK] AAB Release: $aabDst ($([Math]::Round((Get-Item $aabDst).Length/1MB, 2)) MB)" -ForegroundColor Green
}

# Verificar firma con apksigner
$apksigner = Get-ChildItem (Join-Path $env:ANDROID_HOME "build-tools\*\apksigner.bat") -ErrorAction SilentlyContinue |
    Sort-Object FullName -Descending | Select-Object -First 1
if ($apksigner) {
    Write-Host "`n=== Verificación de firma (apksigner) ===" -ForegroundColor Cyan
    & $apksigner.FullName verify --print-certs $apkDst
    if ($LASTEXITCODE -ne 0) { throw "apksigner reportó error de firma en $apkDst" }
}
