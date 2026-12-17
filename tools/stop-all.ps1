<#
停止由 tools\ 开发脚本记录的后端和前端进程（logs\dev-processes.json）。

用法：
  pwsh tools\stop-all.ps1
  pwsh tools\stop-all.ps1 -StopInfra   # 同时停止 MySQL/Redis/RabbitMQ/Mailpit/Elasticsearch 容器
#>
param(
    [switch]$StopInfra
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$pidFile = Join-Path $repoRoot 'logs\dev-processes.json'
$deployDir = Join-Path $repoRoot 'deploy'
$envFile = Join-Path $deployDir '.env'
$composeFile = Join-Path $deployDir 'docker-compose.yml'

if (Test-Path -LiteralPath $pidFile) {
    $saved = Get-Content -LiteralPath $pidFile -Raw | ConvertFrom-Json
    foreach ($prop in $saved.PSObject.Properties) {
        $entry = $prop.Value
        $pidValue = [int]$entry.pid
        $expectedName = [string]$entry.name
        $proc = Get-Process -Id $pidValue -ErrorAction SilentlyContinue
        if (-not $proc) {
            Write-Host ("{0} 进程（PID {1}）已不存在。" -f $prop.Name, $pidValue) -ForegroundColor DarkGray
            continue
        }
        if ($expectedName -and $proc.ProcessName -ne $expectedName) {
            Write-Host ("PID {0} 已被其他进程 {1} 占用，跳过。" -f $pidValue, $proc.ProcessName) -ForegroundColor Yellow
            continue
        }
        Write-Host ("停止 {0} 进程树（PID {1}）..." -f $prop.Name, $pidValue) -ForegroundColor Cyan
        if ($env:OS -eq 'Windows_NT') {
            & taskkill /PID $pidValue /T /F *> $null
        }
        else {
            Stop-Process -Id $pidValue -Force -ErrorAction SilentlyContinue
        }
    }
    Remove-Item -LiteralPath $pidFile -Force -ErrorAction SilentlyContinue
}
else {
    Write-Host '没有找到 logs\dev-processes.json，跳过后端/前端进程停止。' -ForegroundColor Yellow
}

if ($StopInfra) {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        Write-Host '未找到 Docker，跳过基础设施停止。' -ForegroundColor Yellow
        exit 0
    }
    $composeArgs = @('compose', '-f', $composeFile)
    if (Test-Path -LiteralPath $envFile) {
        $composeArgs = @('compose', '--env-file', $envFile, '-f', $composeFile)
    }
    Write-Host '停止基础设施容器...' -ForegroundColor Cyan
    & docker @composeArgs stop mysql redis rabbitmq mailpit elasticsearch
}
