<#
pc0 一键启动入口：起 nginx 代理 -> 只读体检 pc1 -> 打开浏览器。

日常用法是双击仓库根目录的「一键启动.bat」，它只是本脚本的启动器。也可以直接执行：
  pwsh -File tools\start-entry.ps1                # 启动并打开浏览器
  pwsh -File tools\start-entry.ps1 -Recreate      # 改了代理配置后重建容器
  pwsh -File tools\start-entry.ps1 -NoBrowser     # 只启动，不开浏览器

设计：
  - 只碰 pc0：后端与全部中间件都在服务器（pc1），本脚本对 pc1 只读，不做任何变更。
  - 幂等：代理已在跑就直接复用，可反复执行。
  - 自签证书：HTTPS 自检需要 PowerShell 7 的 -SkipCertificateCheck；
    Windows PowerShell 5.1 下跳过该项，改由明文通道和浏览器验证。
#>
[CmdletBinding()]
param(
    [switch]$Recreate,
    [switch]$NoBrowser
)

$ErrorActionPreference = 'Stop'
try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch {}

$repoRoot = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $repoRoot 'deploy\.env'
$proxyScript = Join-Path $repoRoot 'deploy\start-proxy.ps1'
$distIndex = Join-Path $repoRoot 'frontend\dist\index.html'

$rows = @()
function Add-Row($name, $status, $note) {
    $script:rows += [pscustomobject]@{ 项目 = $name; 状态 = $status; 说明 = $note }
}

function Get-EnvValue([string]$key, [string]$default) {
    if (-not (Test-Path -LiteralPath $envFile)) { return $default }
    $line = Get-Content -LiteralPath $envFile | Where-Object { $_ -match "^\s*$key\s*=" } | Select-Object -First 1
    if (-not $line) { return $default }
    return (($line -split '=', 2)[1]).Trim()
}

function Test-HttpCode([string]$url, [switch]$Insecure, [int]$timeoutSec = 8) {
    try {
        if ($Insecure) {
            $resp = Invoke-WebRequest -Uri $url -TimeoutSec $timeoutSec -UseBasicParsing -SkipCertificateCheck -ErrorAction Stop
        } else {
            $resp = Invoke-WebRequest -Uri $url -TimeoutSec $timeoutSec -UseBasicParsing -ErrorAction Stop
        }
        return $resp.StatusCode
    } catch {
        return $null
    }
}

trap {
    Write-Host ("`n启动失败：" + $_.Exception.Message) -ForegroundColor Red
    if ($rows.Count -gt 0) { $rows | Format-Table -AutoSize -Wrap }
    Write-Host '回滚：docker compose -f deploy\docker-compose.proxy.yml down' -ForegroundColor DarkGray
    exit 1
}

$httpsPort = Get-EnvValue 'NGINX_HTTPS_PORT' '8443'
$plainPort = Get-EnvValue 'NGINX_PORT' '8180'
$serverHost = Get-EnvValue 'SERVER_HOST' '100.79.66.54'
$proxyHost = Get-EnvValue 'PROXY_HOST' '100.97.249.103'
$entryUrl = "https://${proxyHost}:${httpsPort}"
$gatewayUrl = "http://${serverHost}:8090/health"
$canSkipCert = $PSVersionTable.PSVersion.Major -ge 6

Write-Host "`n===== pc0 一键启动 =====" -ForegroundColor Cyan

# ---------- 1. Docker ----------
Write-Host "`n[1/4] Docker 守护进程" -ForegroundColor Cyan
docker info 2>$null | Out-Null
if ($LASTEXITCODE -ne 0) {
    $dockerDesktop = Join-Path $env:LOCALAPPDATA 'Programs\DockerDesktop\Docker Desktop.exe'
    if (-not (Test-Path -LiteralPath $dockerDesktop)) {
        Add-Row 'Docker' '失败' '守护进程不可用，且找不到 Docker Desktop.exe'
        throw 'Docker 不可用，请手动启动 Docker Desktop 后重跑'
    }
    Write-Host '  未运行，正在启动 Docker Desktop（最多等 180 秒）...' -ForegroundColor Yellow
    Start-Process -FilePath $dockerDesktop
    $deadline = (Get-Date).AddSeconds(180)
    $ready = $false
    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Seconds 5
        docker info 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) { $ready = $true; break }
    }
    if (-not $ready) {
        Add-Row 'Docker' '失败' '180 秒内守护进程未就绪'
        throw 'Docker 启动超时'
    }
}
Write-Host '  已在运行' -ForegroundColor Green
Add-Row 'Docker' '正常' ''

# ---------- 2. 入口代理 ----------
Write-Host "`n[2/4] 入口 nginx 代理" -ForegroundColor Cyan
if (-not (Test-Path -LiteralPath $distIndex)) {
    Write-Host '  [警告] 缺 frontend\dist\index.html，代理会返回空页面；先在 frontend 里执行 npm run build' -ForegroundColor Yellow
    Add-Row '前端产物' '警告' '缺 frontend\dist\index.html'
}
$proxyArgs = @()
if ($Recreate) { $proxyArgs += '-Recreate' }
& $proxyScript @proxyArgs
Write-Host '  代理容器已就绪' -ForegroundColor Green
Add-Row '代理 nginx' '正常' "HTTPS $httpsPort / 明文 $plainPort"

# ---------- 3. 体检 ----------
Write-Host "`n[3/4] 体检（只读，不改动 pc1）" -ForegroundColor Cyan

if ($canSkipCert) {
    $httpsCode = Test-HttpCode "https://localhost:${httpsPort}/api/v1/health/ready" -Insecure
    if ($httpsCode) {
        Write-Host ("  HTTPS 入口 {0}    HTTP {1}" -f $httpsPort, $httpsCode) -ForegroundColor Green
        Add-Row 'HTTPS 入口' '正常' $entryUrl
    } else {
        Write-Host ("  HTTPS 入口 {0}    未就绪，看 docker logs kaoyan-nginx" -f $httpsPort) -ForegroundColor Red
        Add-Row 'HTTPS 入口' '异常' 'docker logs kaoyan-nginx'
    }
} else {
    Write-Host '  HTTPS 入口        跳过自检（需 PowerShell 7 才能忽略自签证书）' -ForegroundColor DarkGray
    Add-Row 'HTTPS 入口' '跳过' '用浏览器验证'
}

$plainCode = Test-HttpCode "http://localhost:${plainPort}/api/v1/health/ready"
if ($plainCode) {
    Write-Host ("  明文回滚通道 {0}  HTTP {1}（仅本机可访问）" -f $plainPort, $plainCode) -ForegroundColor Green
    Add-Row '明文通道' '正常' "http://localhost:$plainPort"
} else {
    Write-Host ("  明文回滚通道 {0}  无响应" -f $plainPort) -ForegroundColor Yellow
    Add-Row '明文通道' '异常' "http://localhost:$plainPort 无响应"
}

try {
    $gw = Invoke-RestMethod -Uri $gatewayUrl -TimeoutSec 8
    if ($gw.current) {
        Write-Host ("  pc1 模型网关      current = {0}" -f $gw.current) -ForegroundColor Green
        Add-Row 'pc1 模型网关' '正常' "current=$($gw.current)"
    } else {
        Write-Host '  pc1 模型网关      current = null，问答会 500' -ForegroundColor Yellow
        Write-Host '    修复：ssh pc1 "wsl -d Ubuntu-24.04 -e docker rm -f llm-text"，再发一次 8B 请求让网关重新拉起' -ForegroundColor DarkGray
        Add-Row 'pc1 模型网关' '异常' 'current=null，问答会 500'
    }
} catch {
    Write-Host '  pc1 模型网关      不可达（pc1 掉线或 Tailscale 断开），问答与向量检索不可用' -ForegroundColor Yellow
    Add-Row 'pc1 模型网关' '异常' '不可达'
}

# ---------- 4. 浏览器 ----------
Write-Host "`n[4/4] 打开浏览器" -ForegroundColor Cyan
if ($NoBrowser) {
    Write-Host '  已按 -NoBrowser 跳过' -ForegroundColor DarkGray
} else {
    Start-Process $entryUrl
    Write-Host ("  已打开 {0}（自签证书，首次会提示不安全，选继续访问）" -f $entryUrl) -ForegroundColor Green
}

# ---------- 汇总 ----------
Write-Host ''
$rows | Format-Table -AutoSize -Wrap
$bad = @($rows | Where-Object { $_.状态 -eq '失败' -or $_.状态 -eq '异常' -or $_.状态 -eq '警告' })
if ($bad.Count -eq 0) {
    Write-Host ("全部就绪：{0}`n" -f $entryUrl) -ForegroundColor Green
} else {
    Write-Host ("有 {0} 项需要处理，见上表说明`n" -f $bad.Count) -ForegroundColor Yellow
}
Write-Host '后端与中间件都在 pc1：体检 server\scripts\health-server.ps1，看日志 logs-server.ps1' -ForegroundColor DarkGray
Write-Host '停掉代理：docker compose -f deploy\docker-compose.proxy.yml down' -ForegroundColor DarkGray
