@echo off
chcp 65001 >nul
title Generador APK + AAB Release Firmado - Stream Dock Pro Android
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0packaging\android\build-android-release.ps1" %*
if errorlevel 1 (
    echo.
    echo [ERROR] Fallo la compilacion Android Release. Revisa el mensaje anterior.
    pause
    exit /b 1
)
echo.
pause
