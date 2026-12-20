@echo off
rem 【仅回滚用】正式部署里后端跑在服务器（pc1）容器中，用 server\scripts\start-server.ps1。
rem 本脚本是在 pc0 上以本地进程直接跑后端，只在回滚或本地开发时使用。
setlocal
cd /d "%~dp0"

where pwsh >nul 2>nul
if errorlevel 1 (
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\start-backend.ps1" %*
) else (
    pwsh -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\start-backend.ps1" %*
)

echo.
pause
