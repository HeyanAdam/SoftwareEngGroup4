<#
启动开发环境必需的基础设施：
  MySQL / Redis / RabbitMQ / Mailpit / Elasticsearch 8.15.3 + IK

用法：
  pwsh tools\start-infra.ps1
  pwsh tools\start-infra.ps1 -Rebuild        # Dockerfile 或 IK 插件变更后强制重建 ES 镜像
  pwsh tools\start-infra.ps1 -TimeoutSeconds 300

说明：
  - 首次运行若 deploy\.env 不存在，会从 deploy\.env.example 自动复制一份（不会覆盖已有文件）。
  - 只启动当前应用必需的服务；Kafka / Flink / Milvus / Nginx 仍可用 docker compose 单独启动。
  - Elasticsearch 镜像首次构建需要联网下载 IK 插件，后续直接复用本地镜像。
#>
param(
    [int]$TimeoutSeconds = 240,
    [switch]$Rebuild
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$deployDir = Join-Path $repoRoot 'deploy'
$envFile = Join-Path $deployDir '.env'
$envExample = Join-Path $deployDir '.env.example'
$composeFile = Join-Path $deployDir 'docker-compose.yml'
$esImage = 'kaoyan-elasticsearch:8.15.3-ik'

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw '未找到 Docker。请先安装并启动 Docker Desktop，再重新运行。'
}

& docker compose version *> $null
if ($LASTEXITCODE -ne 0) {
    throw '未找到 Docker Compose v2（docker compose）。请升级 Docker Desktop。'
}

if (-not (Test-Path -LiteralPath $envFile)) {
    Copy-Item -LiteralPath $envExample -Destination $envFile
    Write-Host '已从 deploy\.env.example 生成 deploy\.env（本地配置文件，不会入库）。' -ForegroundColor Yellow
    Write-Host '如需真实大模型/向量模型，请按需填写其中的 LLM_API_KEY、EMBEDDING_API_KEY。' -ForegroundColor DarkGray
}

$composeArgs = @('compose', '--env-file', $envFile, '-f', $composeFile)

& docker image inspect $esImage *> $null
$hasEsImage = ($LASTEXITCODE -eq 0)
if ($Rebuild -or -not $hasEsImage) {
    Write-Host '构建 Elasticsearch 8.15.3 + IK 镜像（首次需要联网，可能耗时 1~3 分钟）...' -ForegroundColor Cyan
    & docker @composeArgs build elasticsearch
    if ($LASTEXITCODE -ne 0) {
        throw 'Elasticsearch 镜像构建失败。请检查 Docker 网络/代理，确认能拉取 elasticsearch 基础镜像并下载 IK 插件。'
    }
}

$services = @('mysql', 'redis', 'rabbitmq', 'mailpit', 'elasticsearch')
Write-Host '启动基础设施：MySQL / Redis / RabbitMQ / Mailpit / Elasticsearch ...' -ForegroundColor Cyan
& docker @composeArgs up -d @services
if ($LASTEXITCODE -ne 0) {
    throw '基础设施启动失败，请检查上方 Docker Compose 日志。'
}

$containers = [ordered]@{
    'kaoyan-mysql'         = 'MySQL'
    'kaoyan-redis'         = 'Redis'
    'kaoyan-rabbitmq'      = 'RabbitMQ'
    'kaoyan-mailpit'       = 'Mailpit'
    'kaoyan-elasticsearch' = 'Elasticsearch'
}

Write-Host ("等待容器就绪（最长 {0} 秒）..." -f $TimeoutSeconds) -ForegroundColor Cyan
$deadline = (Get-Date).AddSeconds($TimeoutSeconds)
$lastReport = ''

while ($true) {
    $pending = @()
    foreach ($container in $containers.Keys) {
        $raw = & docker inspect --format '{{.State.Status}}|{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' $container 2>$null
        if ($LASTEXITCODE -ne 0 -or -not $raw) {
            $pending += "$($containers[$container])(未创建)"
            continue
        }
        $parts = ($raw | Select-Object -First 1) -split '\|', 2
        $status = $parts[0]
        $health = if ($parts.Count -gt 1) { $parts[1] } else { 'none' }
        if ($status -ne 'running') {
            $pending += "$($containers[$container])($status)"
        } elseif ($health -in @('starting', 'unhealthy')) {
            $pending += "$($containers[$container])($health)"
        }
    }

    if ($pending.Count -eq 0) {
        break
    }

    $report = $pending -join '、'
    if ($report -ne $lastReport) {
        Write-Host ("  等待：" + $report) -ForegroundColor DarkGray
        $lastReport = $report
    }
    if ((Get-Date) -ge $deadline) {
        throw ("基础设施在 {0} 秒内未全部就绪：{1}。可执行 docker compose -f deploy\docker-compose.yml ps 查看状态与日志。" -f $TimeoutSeconds, $report)
    }
    Start-Sleep -Seconds 5
}

Write-Host '基础设施已就绪：' -ForegroundColor Green
Write-Host '  MySQL         localhost:3306'
Write-Host '  Redis         localhost:6379'
Write-Host '  RabbitMQ      localhost:5672（管理页 http://localhost:15672）'
Write-Host '  Mailpit       http://localhost:8025'
Write-Host '  Elasticsearch http://localhost:9200'
