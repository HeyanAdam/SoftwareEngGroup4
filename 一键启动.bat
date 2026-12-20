@echo off
rem pc0 one-click entry: starts the nginx proxy, health-checks pc1 (read-only), opens the browser.
rem All logic lives in tools\start-entry.ps1; this file only picks a PowerShell and keeps the window open.
rem Double-click to run. After changing proxy config use:  one-click.bat --recreate
setlocal
cd /d "%~dp0"

set "ARGS="
if /i "%~1"=="--recreate" set "ARGS=-Recreate"
if /i "%~1"=="--no-browser" set "ARGS=-NoBrowser"

where pwsh >nul 2>nul
if errorlevel 1 (
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\start-entry.ps1" %ARGS%
) else (
    pwsh -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\start-entry.ps1" %ARGS%
)

echo.
pause
