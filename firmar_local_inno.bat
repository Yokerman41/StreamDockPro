@echo off
chcp 65001 >nul
title Compilar y Firmar con Certum SimplySign / signtool + Inno Setup - Stream Dock Pro
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0packaging\sign-local.ps1" %*
if errorlevel 1 (
    echo.
    echo [ERROR] Fallo el proceso de compilacion/firma. Revisa el mensaje anterior.
    pause
    exit /b 1
)
echo.
pause
