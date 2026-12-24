<#
.SYNOPSIS
    Compila Stream Dock Pro, firma TODOS los binarios de adentro hacia afuera con signtool.exe
    (compatible con Certum SimplySign Open Source, token USB OV/EV o almacén de Windows)
    y genera el instalador oficial firmado con Inno Setup 6 (incluyendo desinstalador firmado).

.EXAMPLE
    # Con Certum SimplySign abierto e iniciado sesión (selección automática /a):
    .\packaging\sign-local.ps1 -Version "3.2.0"

.EXAMPLE
    # Especificando la huella SHA-1 exacta de tu certificado:
    .\packaging\sign-local.ps1 -Version "3.2.0" -Thumbprint "A1B2C3D4E5F6..."

.EXAMPLE
    # Con archivo .pfx local (no recomendado para producción, útil en pruebas):
    .\packaging\sign-local.ps1 -Version "3.2.0" -PfxPath "C:\certs\dev.pfx" -PfxPassword "clave"
#>
[CmdletBinding()]
param(
    [string]$Version = "3.2.0",
    [string]$Thumbprint = $env:CERT_SHA1_THUMBPRINT,
    [string]$PfxPath = $env:CERT_PFX_PATH,
    [string]$PfxPassword = $env:CERT_PFX_PASSWORD,
    [string]$TimestampUrl = "http://timestamp.digicert.com",
    [switch]$SkipSign
)

$ErrorActionPreference = "Stop"

$RootDir = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$DistDir = Join-Path $RootDir "dist"
$StageDir = Join-Path $DistDir "inno_stage"
$IssPath = Join-Path $RootDir "packaging\inno\StreamDockPro.iss"
$RustManifest = Join-Path $RootDir "pc-companion-rust\Cargo.toml"
$RustExe = Join-Path $RootDir "pc-companion-rust\target\release\pc-companion-rust.exe"
$WpfCsproj = Join-Path $RootDir "pc-companion-winui\StreamDockWinUI\StreamDockWinUI.csproj"

function Find-Tool([string]$Name, [string[]]$ExtraPaths) {
    $cmd = Get-Command $Name -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    foreach ($p in $ExtraPaths) {
        $matches = Get-ChildItem $p -ErrorAction SilentlyContinue | Sort-Object FullName -Descending | Select-Object -First 1
        if ($matches) { return $matches.FullName }
    }
    return $null
}

$SignTool = Find-Tool "signtool.exe" @("C:\Program Files (x86)\Windows Kits\10\bin\*\x64\signtool.exe")
$Iscc = Find-Tool "ISCC.exe" @(
    "C:\Program Files (x86)\Inno Setup 6\ISCC.exe",
    "C:\Program Files\Inno Setup 6\ISCC.exe",
    "$env:LOCALAPPDATA\Programs\Inno Setup 6\ISCC.exe"
)

if (-not $SkipSign -and -not $SignTool) {
    throw @"
No se encontró 'signtool.exe' (Windows 10/11 SDK).
Instálalo con:
  winget install Microsoft.WindowsSDK.10.0.26100
"@
}

if (-not $Iscc) {
    throw @"
No se encontró 'ISCC.exe' (Inno Setup 6).
Instálalo con:
  winget install JRSoftware.InnoSetup
"@
}

function Invoke-CodeSign([string]$FilePath) {
    if ($SkipSign) {
        Write-Host "  [SKIP] Firma omitida (-SkipSign): $FilePath" -ForegroundColor DarkYellow
        return
    }
    if (-not (Test-Path $FilePath)) { throw "Archivo no encontrado para firmar: $FilePath" }

    $signArgs = @("sign", "/fd", "SHA256", "/tr", $TimestampUrl, "/td", "SHA256")
    if (-not [string]::IsNullOrWhiteSpace($PfxPath)) {
        $signArgs += @("/f", $PfxPath)
        if (-not [string]::IsNullOrWhiteSpace($PfxPassword)) {
            $signArgs += @("/p", $PfxPassword)
        }
    } elseif (-not [string]::IsNullOrWhiteSpace($Thumbprint)) {
        $signArgs += @("/sha1", ($Thumbprint -replace '\s+', ''))
    } else {
        # Selección automática del certificado de firma de código activo (ej. Certum SimplySign)
        $signArgs += "/a"
    }
    $signArgs += $FilePath

    Write-Host "  [SIGN] Firmando $(Split-Path -Leaf $FilePath)..." -ForegroundColor Cyan
    & $SignTool @signArgs
    if ($LASTEXITCODE -ne 0) { throw "signtool falló al firmar $FilePath" }

    & $SignTool verify /pa /q $FilePath
    if ($LASTEXITCODE -ne 0) {
        Write-Host "  [AVISO] signtool verify /pa devolvió código $LASTEXITCODE (normal si usas un certificado de pruebas no confiable)." -ForegroundColor Yellow
    } else {
        Write-Host "  [OK] Firma verificada: $(Split-Path -Leaf $FilePath)" -ForegroundColor Green
    }
}

Write-Host "=================================================================" -ForegroundColor Cyan
Write-Host "  Stream Dock Pro v$Version - Compilación, Firma y Setup Inno    " -ForegroundColor Cyan
Write-Host "=================================================================" -ForegroundColor Cyan

# Detener procesos previos si están ejecutándose
foreach ($procName in @("StreamDockPro", "StreamDockWinUI", "pc-companion-rust")) {
    Get-Process -Name $procName -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
}

New-Item -ItemType Directory -Force -Path $DistDir | Out-Null
if (Test-Path $StageDir) { Remove-Item -Recurse -Force $StageDir }
New-Item -ItemType Directory -Force -Path $StageDir | Out-Null

# 1. Compilar y firmar el servidor Rust PRIMERO (de adentro hacia afuera)
Write-Host "`n[1/5] Compilando servidor Rust (release)..." -ForegroundColor Yellow
& cargo build --release --manifest-path $RustManifest
if ($LASTEXITCODE -ne 0) { throw "Error compilando pc-companion-rust" }
Invoke-CodeSign $RustExe

# 2. Compilar y firmar el Editor PC en modo side-by-side (para Inno Setup)
Write-Host "`n[2/5] Compilando Editor PC WPF (.NET 8, side-by-side)..." -ForegroundColor Yellow
$WpfSideOut = Join-Path $DistDir "inno_wpf_out"
if (Test-Path $WpfSideOut) { Remove-Item -Recurse -Force $WpfSideOut }
& dotnet publish $WpfCsproj `
    -c Release -r win-x64 --self-contained true `
    -p:PublishSingleFile=true `
    -p:IncludeNativeLibrariesForSelfExtract=true `
    -p:EnableCompressionInSingleFile=true `
    -p:EmbedRustServer=false `
    -p:AssemblyName=StreamDockPro `
    -p:Version=$Version `
    -p:AssemblyVersion="$Version.0" `
    -p:FileVersion="$Version.0" `
    -o $WpfSideOut
if ($LASTEXITCODE -ne 0) { throw "Error compilando StreamDockPro (side-by-side)" }

Copy-Item (Join-Path $WpfSideOut "StreamDockPro.exe") (Join-Path $StageDir "StreamDockPro.exe") -Force
Copy-Item $RustExe (Join-Path $StageDir "pc-companion-rust.exe") -Force
Remove-Item -Recurse -Force $WpfSideOut
Invoke-CodeSign (Join-Path $StageDir "StreamDockPro.exe")

# Copiar ADB de Google (ya firmado por Google, NO se re-firma)
$AdbCandidates = @(
    (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools"),
    "C:\Android\android-sdk\platform-tools"
)
foreach ($adbDir in $AdbCandidates) {
    if (Test-Path (Join-Path $adbDir "adb.exe")) {
        $stageAdb = Join-Path $StageDir "adb"
        New-Item -ItemType Directory -Force -Path $stageAdb | Out-Null
        foreach ($f in @("adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll")) {
            $src = Join-Path $adbDir $f
            if (Test-Path $src) { Copy-Item $src (Join-Path $stageAdb $f) -Force }
        }
        Write-Host "  + ADB USB (firmado por Google) incluido en el instalador." -ForegroundColor Green
        break
    }
}

# 3. Compilar y firmar el Ejecutable Portable Único (embebe el pc-companion-rust.exe YA firmado)
Write-Host "`n[3/5] Compilando Ejecutable Portable Único (StreamDockPro.exe)..." -ForegroundColor Yellow
$WpfPortOut = Join-Path $DistDir "portable_wpf_out"
if (Test-Path $WpfPortOut) { Remove-Item -Recurse -Force $WpfPortOut }
& dotnet publish $WpfCsproj `
    -c Release -r win-x64 --self-contained true `
    -p:PublishSingleFile=true `
    -p:IncludeNativeLibrariesForSelfExtract=true `
    -p:EnableCompressionInSingleFile=true `
    -p:EmbedRustServer=true `
    -p:AssemblyName=StreamDockPro `
    -p:Version=$Version `
    -p:AssemblyVersion="$Version.0" `
    -p:FileVersion="$Version.0" `
    -o $WpfPortOut
if ($LASTEXITCODE -ne 0) { throw "Error compilando StreamDockPro portable" }

$PortableExe = Join-Path $DistDir "StreamDockPro.exe"
Copy-Item (Join-Path $WpfPortOut "StreamDockPro.exe") $PortableExe -Force
Remove-Item -Recurse -Force $WpfPortOut
Invoke-CodeSign $PortableExe

# 4. Compilar Instalador Inno Setup 6 (con firma integrada de instalador + desinstalador)
Write-Host "`n[4/5] Generando Instalador Inno Setup 6..." -ForegroundColor Yellow
$isccArgs = @(
    "/DAppVersion=$Version",
    "/DSourceDir=$StageDir",
    "/DOutputDirPath=$DistDir"
)
if (-not $SkipSign) {
    if (-not [string]::IsNullOrWhiteSpace($PfxPath)) {
        $signCmd = "`"$SignTool`" sign /fd SHA256 /f `"$PfxPath`" /p `"$PfxPassword`" /tr $TimestampUrl /td SHA256 `$f"
    } elseif (-not [string]::IsNullOrWhiteSpace($Thumbprint)) {
        $cleanThumb = $Thumbprint -replace '\s+', ''
        $signCmd = "`"$SignTool`" sign /fd SHA256 /sha1 $cleanThumb /tr $TimestampUrl /td SHA256 `$f"
    } else {
        $signCmd = "`"$SignTool`" sign /fd SHA256 /a /tr $TimestampUrl /td SHA256 `$f"
    }
    $isccArgs += "/DUseSignTool=1"
    $isccArgs += "/Ssigntool=$signCmd"
}
$isccArgs += $IssPath

& $Iscc @isccArgs
if ($LASTEXITCODE -ne 0) { throw "ISCC (Inno Setup) falló" }

$SetupExe = Join-Path $DistDir "StreamDockPro_Setup_$Version.exe"
if (-not $SkipSign) {
    Write-Host "`n[5/5] Verificando firma final del instalador..." -ForegroundColor Yellow
    & $SignTool verify /pa /v $SetupExe
}

Remove-Item -Recurse -Force $StageDir
Write-Host "`n[OK] Binarios generados:" -ForegroundColor Green
Write-Host "  - Instalador Inno Setup : $SetupExe" -ForegroundColor Green
Write-Host "  - Ejecutable Portable   : $PortableExe" -ForegroundColor Green
