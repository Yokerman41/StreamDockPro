<#
.SYNOPSIS
    Compila Stream Dock Pro (Rust + WPF .NET 8 en modo side-by-side) y genera el paquete .MSIX
    listo para subir a Microsoft Store (Partner Center) o firmar localmente para pruebas.

.EXAMPLE
    # Paquete para Microsoft Store (Partner Center firma el .msix automáticamente al subirlo):
    .\packaging\build-msix.ps1 `
        -Version "3.0.0.0" `
        -PackageName "TU_ID_PARTNER_CENTER.StreamDockPro" `
        -Publisher "CN=XXXXXXXX-XXXX-XXXX-XXXX-XXXXXXXXXXXX" `
        -PublisherDisplayName "Tu Nombre"

.EXAMPLE
    # Paquete firmado con certificado local / Certum SimplySign para instalar fuera de la Store:
    .\packaging\build-msix.ps1 -Version "3.0.0.0" -SignThumbprint "HUELLA_SHA1_DEL_CERTIFICADO"
#>
[CmdletBinding()]
param(
    [string]$Version = "3.0.0.0",
    [string]$PackageName = $env:MSIX_PACKAGE_NAME,
    [string]$Publisher = $env:MSIX_PUBLISHER,
    [string]$PublisherDisplayName = $env:MSIX_PUBLISHER_DISPLAY_NAME,
    [string]$SignThumbprint = $env:CERT_SHA1_THUMBPRINT,
    [string]$TimestampUrl = "http://timestamp.digicert.com",
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"

$RootDir = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$DistDir = Join-Path $RootDir "dist"
$StageDir = Join-Path $DistDir "msix_stage"
$ManifestTemplate = Join-Path $RootDir "packaging\msix\AppxManifest.xml"
$AssetsSource = Join-Path $RootDir "packaging\msix\Assets"

if ([string]::IsNullOrWhiteSpace($PackageName)) { $PackageName = "Yokerman.StreamDockPro" }
if ([string]::IsNullOrWhiteSpace($Publisher)) { $Publisher = "CN=8998D2E0-78ED-4C52-A35D-37BC65119957" }
if ([string]::IsNullOrWhiteSpace($PublisherDisplayName)) { $PublisherDisplayName = "Yokerman" }

# Normalizar versión a 4 componentes (X.Y.Z.0) exigido por MSIX
if ($Version -match '^\d+\.\d+\.\d+$') { $Version = "$Version.0" }
if ($Version -notmatch '^\d+\.\d+\.\d+\.\d+$') {
    throw "La versión MSIX debe tener formato Major.Minor.Build.Revision (ej. 3.0.0.0). Recibido: '$Version'"
}

function Find-WindowsSdkTool([string]$ToolName) {
    $cmd = Get-Command $ToolName -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $found = Get-ChildItem "C:\Program Files (x86)\Windows Kits\10\bin\*\x64\$ToolName" -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending |
        Select-Object -First 1
    if ($found) { return $found.FullName }
    return $null
}

$MakeAppx = Find-WindowsSdkTool "makeappx.exe"
if (-not $MakeAppx) {
    throw @"
No se encontró 'makeappx.exe' (Windows 10/11 SDK).
Instálalo en 1 comando con:
  winget install Microsoft.WindowsSDK.10.0.26100
O compila el paquete automáticamente en GitHub Actions (.github/workflows/release-windows-signpath.yml).
"@
}

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "  Stream Dock Pro - Generador MSIX (Microsoft Store)      " -ForegroundColor Cyan
Write-Host "  Version: $Version | Package: $PackageName" -ForegroundColor Cyan
Write-Host "==========================================================" -ForegroundColor Cyan

New-Item -ItemType Directory -Force -Path $DistDir | Out-Null
if (Test-Path $StageDir) { Remove-Item -Recurse -Force $StageDir }
New-Item -ItemType Directory -Force -Path $StageDir | Out-Null

$RustExe = Join-Path $RootDir "pc-companion-rust\target\release\pc-companion-rust.exe"
$WpfCsproj = Join-Path $RootDir "pc-companion-winui\StreamDockWinUI\StreamDockWinUI.csproj"

if (-not $SkipBuild) {
    Write-Host "`n[1/4] Compilando servidor Rust (release)..." -ForegroundColor Yellow
    & cargo build --release --manifest-path (Join-Path $RootDir "pc-companion-rust\Cargo.toml")
    if ($LASTEXITCODE -ne 0) { throw "Error compilando pc-companion-rust" }

    Write-Host "`n[2/4] Compilando Editor PC WPF (.NET 8, side-by-side para MSIX)..." -ForegroundColor Yellow
    $WpfOut = Join-Path $DistDir "msix_wpf_publish"
    if (Test-Path $WpfOut) { Remove-Item -Recurse -Force $WpfOut }
    & dotnet publish $WpfCsproj `
        -c Release `
        -r win-x64 `
        --self-contained true `
        -p:PublishSingleFile=true `
        -p:IncludeNativeLibrariesForSelfExtract=true `
        -p:EnableCompressionInSingleFile=true `
        -p:EmbedRustServer=false `
        -p:AssemblyName=StreamDockPro `
        -p:Version=$($Version -replace '\.\d+$', '') `
        -p:AssemblyVersion=$Version `
        -p:FileVersion=$Version `
        -o $WpfOut
    if ($LASTEXITCODE -ne 0) { throw "Error compilando StreamDockWinUI" }

    Copy-Item (Join-Path $WpfOut "StreamDockPro.exe") (Join-Path $StageDir "StreamDockPro.exe") -Force
    Remove-Item -Recurse -Force $WpfOut
} else {
    $FallbackWpf = Join-Path $DistDir "StreamDockPro.exe"
    if (-not (Test-Path $FallbackWpf)) { throw "Falta $FallbackWpf para usar -SkipBuild" }
    Copy-Item $FallbackWpf (Join-Path $StageDir "StreamDockPro.exe") -Force
}

if (-not (Test-Path $RustExe)) { throw "No se encontró $RustExe" }
Copy-Item $RustExe (Join-Path $StageDir "pc-companion-rust.exe") -Force

# Copiar ADB oficial de Google (ya firmado por Google) si existe en el equipo/runner
$AdbCandidates = @(
    (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools"),
    "C:\Android\android-sdk\platform-tools"
)
foreach ($adbDir in $AdbCandidates) {
    if (Test-Path (Join-Path $adbDir "adb.exe")) {
        $stageAdb = Join-Path $StageDir "adb"
        New-Item -ItemType Directory -Force -Path $stageAdb | Out-Null
        foreach ($f in @("adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll")) {
            $srcFile = Join-Path $adbDir $f
            if (Test-Path $srcFile) { Copy-Item $srcFile (Join-Path $stageAdb $f) -Force }
        }
        Write-Host "  + ADB USB incluido desde $adbDir" -ForegroundColor Green
        break
    }
}

Write-Host "`n[3/4] Preparando AppxManifest.xml y Assets visuales..." -ForegroundColor Yellow
Copy-Item $AssetsSource (Join-Path $StageDir "Assets") -Recurse -Force

$ManifestXml = Get-Content -Raw -Encoding UTF8 $ManifestTemplate
$ManifestXml = $ManifestXml.Replace("__PACKAGE_NAME__", $PackageName)
$ManifestXml = $ManifestXml.Replace("__PUBLISHER__", $Publisher)
$ManifestXml = $ManifestXml.Replace("__PUBLISHER_DISPLAY_NAME__", $PublisherDisplayName)
$ManifestXml = $ManifestXml.Replace("__VERSION__", $Version)
[System.IO.File]::WriteAllText((Join-Path $StageDir "AppxManifest.xml"), $ManifestXml, (New-Object System.Text.UTF8Encoding($false)))

$MsixOutput = Join-Path $DistDir "StreamDockPro_${Version}_x64.msix"
if (Test-Path $MsixOutput) { Remove-Item -Force $MsixOutput }

Write-Host "`n[4/4] Empaquetando MSIX con makeappx.exe..." -ForegroundColor Yellow
& $MakeAppx pack /d $StageDir /p $MsixOutput /o
if ($LASTEXITCODE -ne 0) { throw "Error ejecutando makeappx.exe" }

if (-not [string]::IsNullOrWhiteSpace($SignThumbprint)) {
    $SignTool = Find-WindowsSdkTool "signtool.exe"
    if (-not $SignTool) { throw "No se encontró signtool.exe para firmar el .msix" }
    Write-Host "`n[+] Firmando MSIX con certificado SHA1=$SignThumbprint..." -ForegroundColor Green
    & $SignTool sign /fd SHA256 /sha1 $SignThumbprint /tr $TimestampUrl /td SHA256 $MsixOutput
    if ($LASTEXITCODE -ne 0) { throw "Error firmando $MsixOutput" }
} else {
    Write-Host "`n[i] MSIX generado sin firma local (listo para subir directamente a Microsoft Partner Center)." -ForegroundColor Cyan
}

Remove-Item -Recurse -Force $StageDir
Write-Host "`n[OK] Paquete MSIX generado en: $MsixOutput" -ForegroundColor Green
