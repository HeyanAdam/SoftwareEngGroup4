<#
一键启动 pc0 全部服务：Docker Desktop → 中间件容器 → 后端 → 识别服务，并检查 pc1 模型网关。

用法：
  pwsh -File tools\start-pc0.ps1                  # 全量启动
  pwsh -File tools\start-pc0.ps1 -SkipVision      # 不启动识别服务
  pwsh -File tools\start-pc0.ps1 -SkipBackend     # 只起中间件和识别服务

设计：
  - 幂等：已在跑的服务直接跳过，可反复执行。
  - 保守：只启动已存在的容器，缺容器时只给命令，不擅自用 compose 重建（避免动数据卷）。
  - 不改 pc1：网关不可用时只提示修复命令，服务器变更由人决定。
#>
param(
    [switch]$SkipBackend,
    [switch]$SkipVision
)

$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch {}

# 右键“使用 PowerShell 运行”时窗口由 explorer 拉起，脚本一结束（或一出错）就会闪退，
# 什么都看不到。只有父进程是 explorer 才在末尾暂停，从终端运行不受影响。
$parentPid = (Get-CimInstance Win32_Process -Filter "ProcessId=$PID").ParentProcessId
$fromExplorer = (Get-Process -Id $parentPid -ErrorAction SilentlyContinue).ProcessName -eq 'explorer'

function Pause-IfNeeded {
    if ($fromExplorer) { Read-Host "`n按回车键关闭窗口" | Out-Null }
}

trap {
    Write-Host ("`n脚本异常终止：" + $_.Exception.Message) -ForegroundColor Red
    Pause-IfNeeded
    exit 1
}

$repoRoot     = Split-Path -Parent $PSScriptRoot
$composeFile  = Join-Path $repoRoot 'deploy\docker-compose.yml'
$envFile      = Join-Path $repoRoot 'deploy\.env'
$logDir       = Join-Path $repoRoot 'logs'
$visionDir    = Join-Path $repoRoot 'vision-service'
$jarPath      = Join-Path $repoRoot 'backend\target\kaoyan-backend-1.0.0.jar'
$dockerDesktop = Join-Path $env:LOCALAPPDATA 'Programs\DockerDesktop\Docker Desktop.exe'
$gatewayUrl   = 'http://100.79.66.54:8090/health'

# Service 为 null 表示该容器不由 deploy\docker-compose.yml 管理（minio 段被注释）
$containers = @(
    @{ Name = 'kaoyan-mysql';    Service = 'mysql' },
    @{ Name = 'kaoyan-redis';    Service = 'redis' },
    @{ Name = 'kaoyan-rabbitmq'; Service = 'rabbitmq' },
    @{ Name = 'kaoyan-kafka';    Service = 'kafka' },
    @{ Name = 'kaoyan-nginx';    Service = 'nginx' },
    @{ Name = 'kaoyan-mailpit';  Service = 'mailpit' },
    @{ Name = 'kaoyan-minio';    Service = $null }
)

$rows = @()
function Add-Row($name, $status, $note) {
    $script:rows += [pscustomobject]@{ 服务 = $name; 状态 = $status; 说明 = $note }
}

function Get-EnvValue([string]$key, [string]$default) {
    if (-not (Test-Path $envFile)) { return $default }
    $line = Get-Content -LiteralPath $envFile | Where-Object { $_ -match "^\s*$key\s*=" } | Select-Object -First 1
    if (-not $line) { return $default }
    return (($line -split '=', 2)[1]).Trim()
}

function Test-Http([string]$url, [int]$timeoutSec = 5) {
    try {
        $resp = Invoke-WebRequest -Uri $url -TimeoutSec $timeoutSec -UseBasicParsing -ErrorAction Stop
        return $resp.StatusCode -eq 200
    } catch { return $false }
}

function Wait-Http([string]$url, [int]$timeoutSec, [string]$label) {
    $deadline = (Get-Date).AddSeconds($timeoutSec)
    while ((Get-Date) -lt $deadline) {
        if (Test-Http $url 5) { return $true }
        Start-Sleep -Seconds 3
    }
    Write-Host ("  {0} 在 {1} 秒内未就绪：{2}" -f $label, $timeoutSec, $url) -ForegroundColor Red
    return $false
}

function Docker-Ready {
    docker info 2>$null | Out-Null
    return $LASTEXITCODE -eq 0
}

function Get-ContainerState([string]$name) {
    $out = docker inspect -f '{{.State.Running}}|{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' $name 2>$null
    if ($LASTEXITCODE -ne 0 -or -not $out) { return $null }
    $parts = ([string]$out) -split '\|'
    return [pscustomobject]@{ Running = ($parts[0] -eq 'true'); Health = $parts[1] }
}

# ---------- 1. Docker Desktop ----------
Write-Host "`n===== pc0 一键启动 =====" -ForegroundColor Cyan
Write-Host "`n[1/5] Docker 守护进程" -ForegroundColor Cyan
if (Docker-Ready) {
    Write-Host '  已在运行' -ForegroundColor Green
} else {
    if (-not (Test-Path $dockerDesktop)) {
        Write-Host ("  找不到 Docker Desktop：{0}" -f $dockerDesktop) -ForegroundColor Red
        Add-Row 'Docker' '失败' '请手动启动 Docker Desktop 后重跑'
        throw 'Docker 不可用，后续步骤无法执行'
    }
    Write-Host '  未运行，启动 Docker Desktop...' -ForegroundColor Yellow
    Start-Process -FilePath $dockerDesktop
    $deadline = (Get-Date).AddSeconds(180)
    $ready = $false
    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Seconds 5
        if (Docker-Ready) { $ready = $true; break }
    }
    if (-not $ready) {
        Add-Row 'Docker' '失败' '180 秒内守护进程未就绪'
        throw 'Docker 启动超时'
    }
    Write-Host '  守护进程已就绪' -ForegroundColor Green
}
Add-Row 'Docker' '正常' ''

# ---------- 2. 中间件容器 ----------
Write-Host "`n[2/5] 中间件容器" -ForegroundColor Cyan
foreach ($c in $containers) {
    $state = Get-ContainerState $c.Name
    if ($null -eq $state) {
        $hint = if ($c.Service) {
            "docker compose -f deploy\docker-compose.yml up -d $($c.Service)"
        } else {
            'minio 段在 compose 里被注释，需手动 docker run 或取消注释后 up -d'
        }
        Write-Host ("  {0,-18} 缺失" -f $c.Name) -ForegroundColor Yellow
        Add-Row $c.Name '缺失' $hint
        continue
    }

    if (-not $state.Running) {
        Write-Host ("  {0,-18} 启动中..." -f $c.Name) -ForegroundColor Yellow
        docker start $c.Name | Out-Null
    }

    $deadline = (Get-Date).AddSeconds(120)
    $ok = $false
    while ((Get-Date) -lt $deadline) {
        $now = Get-ContainerState $c.Name
        if ($now -and $now.Running -and ($now.Health -eq 'healthy' -or $now.Health -eq 'none')) { $ok = $true; break }
        Start-Sleep -Seconds 3
    }
    if ($ok) {
        Write-Host ("  {0,-18} 就绪" -f $c.Name) -ForegroundColor Green
        Add-Row $c.Name '正常' ''
    } else {
        Write-Host ("  {0,-18} 未通过健康检查" -f $c.Name) -ForegroundColor Red
        Add-Row $c.Name '异常' "docker logs $($c.Name)"
    }
}

# ---------- 3. 后端 ----------
Write-Host "`n[3/5] 后端" -ForegroundColor Cyan
$port = Get-EnvValue 'SERVER_PORT' '8080'
$backendUrl = "http://localhost:$port/api/v1/auth/captcha"
if ($SkipBackend) {
    Write-Host '  已按 -SkipBackend 跳过' -ForegroundColor DarkGray
    Add-Row '后端' '跳过' '-SkipBackend'
} elseif (Test-Http $backendUrl) {
    Write-Host ("  已在运行（{0}）" -f $backendUrl) -ForegroundColor Green
    Add-Row '后端' '正常' "端口 $port"
} else {
    if (-not (Test-Path $jarPath)) {
        Write-Host ("  缺少 {0}，请先执行 mvn -DskipTests package" -f $jarPath) -ForegroundColor Red
        Add-Row '后端' '失败' 'jar 不存在，先 mvn -DskipTests package'
    } else {
        $java = Get-Command java -ErrorAction SilentlyContinue
        if (-not $java) {
            Write-Host '  PATH 里找不到 java（需 JDK 17）' -ForegroundColor Red
            Add-Row '后端' '失败' 'PATH 里找不到 java'
        } else {
            $listener = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
            if ($listener) {
                $msg = "端口 $port 被 PID $($listener.OwningProcess) 占用但健康检查不通过"
                Write-Host ("  {0}，未自动结束进程" -f $msg) -ForegroundColor Red
                Add-Row '后端' '失败' $msg
            } else {
                New-Item -ItemType Directory -Force -Path $logDir | Out-Null
                Write-Host '  启动中（日志 logs\backend-stdout.log）...' -ForegroundColor Yellow
                Start-Process -FilePath $java.Source `
                    -ArgumentList '-jar', $jarPath `
                    -WorkingDirectory $repoRoot `
                    -WindowStyle Hidden `
                    -RedirectStandardOutput (Join-Path $logDir 'backend-stdout.log') `
                    -RedirectStandardError (Join-Path $logDir 'backend-stderr.log')
                if (Wait-Http $backendUrl 180 '后端') {
                    Write-Host '  就绪' -ForegroundColor Green
                    Add-Row '后端' '正常' "端口 $port"
                } else {
                    Add-Row '后端' '失败' '看 logs\backend-stdout.log'
                }
            }
        }
    }
}

# ---------- 4. 识别服务 ----------
Write-Host "`n[4/5] 识别服务（vision-service）" -ForegroundColor Cyan
$visionUrl = 'http://127.0.0.1:8300/health'
if ($SkipVision) {
    Write-Host '  已按 -SkipVision 跳过' -ForegroundColor DarkGray
    Add-Row '识别服务' '跳过' '-SkipVision'
} elseif (Test-Http $visionUrl) {
    Write-Host '  已在运行' -ForegroundColor Green
    Add-Row '识别服务' '正常' '8300'
} else {
    $shell = Get-Command pwsh -ErrorAction SilentlyContinue
    $shellPath = if ($shell) { $shell.Source } else { 'powershell.exe' }
    Write-Host '  启动中（首次识别要加载模型，约 35 秒）...' -ForegroundColor Yellow
    Start-Process -FilePath $shellPath `
        -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $visionDir 'start-service.ps1') `
        -WorkingDirectory $visionDir `
        -WindowStyle Hidden `
        -RedirectStandardOutput (Join-Path $visionDir 'service.log') `
        -RedirectStandardError (Join-Path $visionDir 'service.err.log')
    if (Wait-Http $visionUrl 120 '识别服务') {
        Write-Host '  就绪' -ForegroundColor Green
        Add-Row '识别服务' '正常' '8300'
    } else {
        Add-Row '识别服务' '失败' '看 vision-service\service.err.log'
    }
}

# ---------- 5. pc1 模型网关（只读检查） ----------
Write-Host "`n[5/5] pc1 模型网关（只检查，不改动）" -ForegroundColor Cyan
try {
    $gw = Invoke-RestMethod -Uri $gatewayUrl -TimeoutSec 8
    if ($gw.current) {
        Write-Host ("  current = {0}" -f $gw.current) -ForegroundColor Green
        Add-Row 'pc1 网关' '正常' $gw.current
    } else {
        Write-Host '  current = null：文本模型后端不可用，问答会 500' -ForegroundColor Yellow
        Write-Host '    修复：ssh pc1 "wsl -d Ubuntu-24.04 -e docker rm -f llm-text"，再发一次 8B 请求让网关重新拉起' -ForegroundColor DarkGray
        Add-Row 'pc1 网关' '异常' 'current=null，问答会 500'
    }
} catch {
    Write-Host '  网关不可达（pc1 掉线或 Tailscale 断开）' -ForegroundColor Yellow
    Add-Row 'pc1 网关' '异常' '不可达，问答与向量检索不可用'
}

# ---------- 汇总 ----------
Write-Host ''
$rows | Format-Table -AutoSize -Wrap
$bad = @($rows | Where-Object { $_.状态 -eq '失败' -or $_.状态 -eq '异常' -or $_.状态 -eq '缺失' })
if ($bad.Count -eq 0) {
    Write-Host "全部就绪：前端 http://localhost:$((Get-EnvValue 'NGINX_PORT' '8088'))  后端 http://localhost:$port`n" -ForegroundColor Green
} else {
    Write-Host ("有 {0} 项需要处理，见上表说明`n" -f $bad.Count) -ForegroundColor Yellow
}

Pause-IfNeeded
