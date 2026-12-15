<#
一键启动开发环境（终端版）：
  1. 基础设施：MySQL / Redis / RabbitMQ / Mailpit / Elasticsearch(含 IK)
  2. 后端：mvn spring-boot:run（端口 8080）
  3. 前端：Vite 开发服务（端口 5173）

搜索索引会在后端启动后自动初始化，不需要手工调用 reindex。

用法：
  pwsh tools\start-all.ps1
  pwsh tools\start-all.ps1 -SkipInstall   # 已有 node_modules 时跳过 npm install
  pwsh tools\start-all.ps1 -NoOpen        # 不自动打开浏览器

停止后端和前端：
  pwsh tools\stop-all.ps1

日志位置：
  logs\dev-backend.out.log / logs\dev-backend.err.log
  logs\dev-frontend.out.log / logs\dev-frontend.err.log
#>
param(
    [switch]$SkipInstall,
    [switch]$NoOpen,
    [int]$StartupTimeoutSeconds = 180
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$backendDir = Join-Path $repoRoot 'backend'
$frontendDir = Join-Path $repoRoot 'frontend'
$logDir = Join-Path $repoRoot 'logs'
$pidFile = Join-Path $logDir 'dev-processes.json'
New-Item -ItemType Directory -Path $logDir -Force | Out-Null

function Test-LocalPort {
    param([int]$Port)
    $client = [System.Net.Sockets.TcpClient]::new()
    try {
        $task = $client.ConnectAsync('127.0.0.1', $Port)
        return $task.Wait(500) -and $client.Connected
    }
    catch {
        return $false
    }
    finally {
        $client.Dispose()
    }
}

function Wait-HttpReady {
    param(
        [string]$Url,
        [int]$TimeoutSeconds,
        [System.Diagnostics.Process]$Process,
        [string]$ErrorLog
    )
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        if ($Process -and $Process.HasExited) {
            $tail = if ((Test-Path -LiteralPath $ErrorLog) -and (Get-Item -LiteralPath $ErrorLog).Length -gt 0) {
                (Get-Content -LiteralPath $ErrorLog -Tail 20) -join [Environment]::NewLine
            }
            else {
                '（错误日志为空）'
            }
            throw ("进程提前退出（exit={0}）。最近日志：{1}{2}" -f $Process.ExitCode, [Environment]::NewLine, $tail)
        }
        try {
            $response = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 2
            $ready = $response.StatusCode -eq 200
            if ($ready -and $Url -like '*/api/v1/health/ready') {
                $body = $response.Content | ConvertFrom-Json
                $ready = ($body.status -eq 'UP')
            }
            if ($ready) {
                return
            }
        }
        catch {
            # 服务还在启动，继续等待
        }
        Start-Sleep -Seconds 2
    }
    throw ("等待 {0} 就绪超时（{1} 秒），请查看 {2} 下的日志。" -f $Url, $TimeoutSeconds, $logDir)
}

function Save-ProcessInfo {
    param([hashtable]$Entries)
    $existing = @{}
    if (Test-Path -LiteralPath $pidFile) {
        try {
            $saved = Get-Content -LiteralPath $pidFile -Raw | ConvertFrom-Json
            foreach ($prop in $saved.PSObject.Properties) {
                $existing[$prop.Name] = @{
                    pid  = [int]$prop.Value.pid
                    name = [string]$prop.Value.name
                }
            }
        }
        catch {
            $existing = @{}
        }
    }
    foreach ($key in $Entries.Keys) {
        $existing[$key] = $Entries[$key]
    }
    $existing | ConvertTo-Json | Set-Content -LiteralPath $pidFile -Encoding UTF8
}

Write-Host '========== 一键启动开发环境 ==========' -ForegroundColor Cyan
& (Join-Path $PSScriptRoot 'start-infra.ps1')

$backendProc = $null
$frontendProc = $null
$newPids = @{}

# ---------- 前端依赖 ----------
$nodeModules = Join-Path $frontendDir 'node_modules'
if (-not $SkipInstall -and -not (Test-Path -LiteralPath $nodeModules)) {
    $npm = Get-Command npm.cmd,npm -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $npm) {
        throw '未找到 npm，请先安装 Node.js 并加入 PATH。'
    }
    Write-Host '首次运行：安装前端依赖（npm install）...' -ForegroundColor Cyan
    Push-Location $frontendDir
    try {
        & $npm.Source install
        if ($LASTEXITCODE -ne 0) {
            throw 'npm install 失败，请检查 Node.js / npm 与网络。'
        }
    }
    finally {
        Pop-Location
    }
}

# ---------- 启动后端 ----------
if (Test-LocalPort 8080) {
    Write-Host '后端端口 8080 已在监听，复用现有进程。' -ForegroundColor Yellow
}
else {
    $mvn = Get-Command mvn.cmd,mvn -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $mvn) {
        throw '未找到 Maven，请安装 Maven 并加入 PATH，或在 IntelliJ IDEA 中运行「一键启动」。'
    }
    $backendOut = Join-Path $logDir 'dev-backend.out.log'
    $backendErr = Join-Path $logDir 'dev-backend.err.log'
    Remove-Item -LiteralPath $backendOut, $backendErr -ErrorAction SilentlyContinue

    $shell = if (Get-Command pwsh -ErrorAction SilentlyContinue) { 'pwsh' } else { 'powershell.exe' }
    Write-Host '启动后端（日志：logs\dev-backend.*.log）...' -ForegroundColor Cyan
    $backendProc = Start-Process -FilePath $shell `
        -ArgumentList @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-Command', 'mvn spring-boot:run') `
        -WorkingDirectory $backendDir `
        -RedirectStandardOutput $backendOut `
        -RedirectStandardError $backendErr `
        -WindowStyle Hidden `
        -PassThru
    $newPids['backend'] = @{ pid = $backendProc.Id; name = $backendProc.ProcessName }
}

# ---------- 启动前端 ----------
if (Test-LocalPort 5173) {
    Write-Host '前端端口 5173 已在监听，复用现有进程。' -ForegroundColor Yellow
}
else {
    $node = Get-Command node.exe,node -ErrorAction SilentlyContinue | Select-Object -First 1
    $viteCli = Join-Path $frontendDir 'node_modules\vite\bin\vite.js'
    if (-not $node) {
        throw '未找到 Node.js，请先安装 Node.js 并加入 PATH。'
    }
    if (-not (Test-Path -LiteralPath $viteCli)) {
        throw '未找到前端依赖，请先运行：cd frontend; npm install'
    }

    $frontendOut = Join-Path $logDir 'dev-frontend.out.log'
    $frontendErr = Join-Path $logDir 'dev-frontend.err.log'
    Remove-Item -LiteralPath $frontendOut, $frontendErr -ErrorAction SilentlyContinue

    Write-Host '启动前端 Vite（日志：logs\dev-frontend.*.log）...' -ForegroundColor Cyan
    $frontendProc = Start-Process -FilePath $node.Source `
        -ArgumentList @("`"$viteCli`"") `
        -WorkingDirectory $frontendDir `
        -RedirectStandardOutput $frontendOut `
        -RedirectStandardError $frontendErr `
        -WindowStyle Hidden `
        -PassThru
    $newPids['frontend'] = @{ pid = $frontendProc.Id; name = $frontendProc.ProcessName }
}

if ($newPids.Count -gt 0) {
    Save-ProcessInfo $newPids
}

Write-Host '等待后端就绪...' -ForegroundColor Cyan
Wait-HttpReady -Url 'http://127.0.0.1:8080/api/v1/health/ready' -TimeoutSeconds $StartupTimeoutSeconds `
    -Process $backendProc -ErrorLog (Join-Path $logDir 'dev-backend.err.log')

Write-Host '等待前端就绪...' -ForegroundColor Cyan
Wait-HttpReady -Url 'http://127.0.0.1:5173/' -TimeoutSeconds $StartupTimeoutSeconds `
    -Process $frontendProc -ErrorLog (Join-Path $logDir 'dev-frontend.err.log')

Write-Host ''
Write-Host '开发环境已启动：' -ForegroundColor Green
Write-Host '  前端          http://localhost:5173'
Write-Host '  后端          http://localhost:8080'
Write-Host '  Swagger       http://localhost:8080/swagger-ui/index.html'
Write-Host '  Elasticsearch http://localhost:9200'
Write-Host ''
Write-Host '搜索索引会在后端启动后自动初始化；若当前数据库还没有已发布资料，结果为空属于正常现象。' -ForegroundColor DarkGray
Write-Host '关闭后端和前端：pwsh tools\stop-all.ps1' -ForegroundColor DarkGray
Write-Host '日志目录：logs\' -ForegroundColor DarkGray

if (-not $NoOpen) {
    Start-Process 'http://localhost:5173'
}
