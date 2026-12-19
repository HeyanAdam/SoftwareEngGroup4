<#
启动可供 Nginx 负载均衡的三个本机后端节点：8080 / 18080 / 18081。

用法：
  pwsh tools\start-backend-cluster.ps1
  pwsh tools\start-backend-cluster.ps1 -SkipInfra
  pwsh tools\start-backend-cluster.ps1 -SkipBuild
  pwsh tools\start-backend-cluster.ps1 -Ports 8080,18080,18081

脚本会复用端口上已经健康运行的后端，只启动缺失节点。新进程使用
backend\target 下的可执行 JAR，日志写入 logs\backend-cluster。
#>
param(
    [int[]]$Ports = @(8080, 18080, 18081),
    [switch]$SkipBuild,
    [switch]$SkipInfra,
    [int]$TimeoutSeconds = 180
)

$ErrorActionPreference = 'Stop'

if ($Ports.Count -lt 2) {
    throw '负载均衡至少需要两个后端端口。'
}

$repoRoot = Split-Path -Parent $PSScriptRoot
$backendDir = Join-Path $repoRoot 'backend'
$logDir = Join-Path $repoRoot 'logs\backend-cluster'

if (-not $SkipInfra) {
    & (Join-Path $PSScriptRoot 'start-infra.ps1')
}

New-Item -ItemType Directory -Path $logDir -Force | Out-Null

if (-not $SkipBuild) {
    Write-Host '构建后端可执行 JAR...' -ForegroundColor Cyan
    Push-Location $backendDir
    try {
        & mvn -q -DskipTests package
        if ($LASTEXITCODE -ne 0) {
            throw '后端构建失败。'
        }
    }
    finally {
        Pop-Location
    }
}

$jar = Get-ChildItem -LiteralPath (Join-Path $backendDir 'target') -Filter '*.jar' |
    Where-Object { $_.Name -notmatch '(original|sources|javadoc)' } |
    Sort-Object LastWriteTime -Descending |
    Select-Object -First 1

if (-not $jar) {
    throw '未找到后端 JAR，请先移除 -SkipBuild 完成构建。'
}

function Test-BackendHealth {
    param([int]$Port)
    try {
        $response = Invoke-WebRequest `
            -UseBasicParsing `
            -Uri ("http://127.0.0.1:{0}/api/v1/health/live" -f $Port) `
            -TimeoutSec 2
        return $response.StatusCode -eq 200
    }
    catch {
        return $false
    }
}

$nodes = @()
$started = @()

foreach ($port in $Ports | Select-Object -Unique) {
    $listener = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
        Select-Object -First 1

    if ($listener) {
        if (Test-BackendHealth $port) {
            $nodes += [pscustomobject]@{
                Port = $port
                Pid = $listener.OwningProcess
                Managed = $false
            }
            Write-Host ("复用已运行的后端：端口 {0}，PID {1}" -f $port, $listener.OwningProcess) -ForegroundColor DarkGray
            continue
        }
        throw ("端口 {0} 已被 PID {1} 占用，但健康检查未通过；请先处理该进程。" -f $port, $listener.OwningProcess)
    }

    $stdout = Join-Path $logDir ("backend-{0}.stdout.log" -f $port)
    $stderr = Join-Path $logDir ("backend-{0}.stderr.log" -f $port)
    $process = Start-Process `
        -FilePath 'java' `
        -ArgumentList @('-jar', $jar.FullName, ("--server.port={0}" -f $port)) `
        -WorkingDirectory $backendDir `
        -WindowStyle Hidden `
        -RedirectStandardOutput $stdout `
        -RedirectStandardError $stderr `
        -PassThru

    $started += $process
    $nodes += [pscustomobject]@{
        Port = $port
        Pid = $process.Id
        Managed = $true
    }
    Write-Host ("已启动后端节点：端口 {0}，PID {1}" -f $port, $process.Id) -ForegroundColor Green
}

$deadline = (Get-Date).AddSeconds($TimeoutSeconds)
foreach ($node in $nodes) {
    while (-not (Test-BackendHealth $node.Port)) {
        $process = Get-Process -Id $node.Pid -ErrorAction SilentlyContinue
        if (-not $process) {
            foreach ($child in $started) {
                Stop-Process -Id $child.Id -Force -ErrorAction SilentlyContinue
            }
            throw ("后端节点 {0} 已退出，请查看 {1}" -f $node.Port, $logDir)
        }
        if ((Get-Date) -ge $deadline) {
            foreach ($child in $started) {
                Stop-Process -Id $child.Id -Force -ErrorAction SilentlyContinue
            }
            throw ("等待后端节点 {0} 就绪超时，请查看 {1}" -f $node.Port, $logDir)
        }
        Start-Sleep -Seconds 2
    }
    Write-Host ("节点健康检查通过：http://127.0.0.1:{0}" -f $node.Port) -ForegroundColor DarkGray
}

$stateFile = Join-Path $logDir 'cluster-nodes.json'
$nodes | ConvertTo-Json | Set-Content -LiteralPath $stateFile -Encoding utf8

Write-Host ''
Write-Host '后端集群已就绪：' -ForegroundColor Green
foreach ($node in $nodes) {
    Write-Host ("  http://127.0.0.1:{0}" -f $node.Port)
}
Write-Host ("节点状态：{0}" -f $stateFile) -ForegroundColor DarkGray
Write-Host '启动或重建 Nginx 后访问 http://localhost:8088，API 会自动负载均衡。' -ForegroundColor Cyan
