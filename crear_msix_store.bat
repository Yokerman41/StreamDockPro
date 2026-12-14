@echo off
chcp 65001 >nul
title Generador MSIX para Microsoft Store - Stream Dock Pro
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0packaging\build-msix.ps1" %*
if errorlevel 1 (
    echo.
    echo [ERROR] Fallo la generacion del paquete MSIX. Revisa el mensaje anterior.
    pause
    exit /b 1
)
echo.
pause
