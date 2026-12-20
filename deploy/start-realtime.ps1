param(
    [switch]$SkipBuild
)

# 【仅回滚用】本脚本针对 pc0 的 deploy\docker-compose.yml 全量栈。
# 正式部署里 Flink 跑在服务器（pc1），用 server\scripts\submit-flink-job.ps1。

$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent $PSScriptRoot
$jobDir = Join-Path $repoRoot "stream-jobs\realtime-recommendation"
$jarPath = Join-Path $jobDir "target\realtime-recommendation.jar"
$composeFile = Join-Path $PSScriptRoot "docker-compose.yml"
$envFile = Join-Path $PSScriptRoot ".env.example"

if (-not $SkipBuild) {
    Push-Location $jobDir
    try {
        mvn clean package
        if ($LASTEXITCODE -ne 0) {
            throw "Flink 作业构建失败"
        }
    }
    finally {
        Pop-Location
    }
}

if (-not (Test-Path -LiteralPath $jarPath)) {
    throw "未找到 Flink JAR：$jarPath。请先执行 mvn clean package。"
}

docker compose --env-file $envFile -f $composeFile up -d `
    kafka redis flink-jobmanager flink-taskmanager
if ($LASTEXITCODE -ne 0) {
    throw "Kafka / Flink 基础设施启动失败"
}

$raw = docker exec kaoyan-flink-jobmanager `
    wget -qO- http://localhost:8081/jobs/overview 2>$null
$existing = @((($raw | ConvertFrom-Json).jobs) | Where-Object {
    $_.name -eq "kaoyan-realtime-recommendation-profile" -and
    $_.state -in @("RUNNING", "INITIALIZING", "RESTARTING")
})
if ($existing.Count -gt 0) {
    Write-Host "Flink 实时画像作业已在运行，无需重复提交："
    $existing | Select-Object name, state, jid | Format-Table -AutoSize
    exit 0
}

docker cp $jarPath kaoyan-flink-jobmanager:/tmp/realtime-recommendation.jar
if ($LASTEXITCODE -ne 0) {
    throw "复制 Flink JAR 失败"
}

docker exec kaoyan-flink-jobmanager `
    flink run -d /tmp/realtime-recommendation.jar
if ($LASTEXITCODE -ne 0) {
    throw "提交 Flink 作业失败"
}

$deadline = (Get-Date).AddSeconds(45)
do {
    Start-Sleep -Seconds 2
    $raw = docker exec kaoyan-flink-jobmanager `
        wget -qO- http://localhost:8081/jobs/overview 2>$null
    $jobs = ($raw | ConvertFrom-Json).jobs
    $running = @($jobs | Where-Object {
        $_.name -eq "kaoyan-realtime-recommendation-profile" -and $_.state -eq "RUNNING"
    })
} while ($running.Count -eq 0 -and (Get-Date) -lt $deadline)

if ($running.Count -eq 0) {
    throw "Flink 作业未在 45 秒内进入 RUNNING，请检查 http://localhost:8081"
}

Write-Host "Flink 实时画像作业已运行："
$running | Select-Object name, state, jid | Format-Table -AutoSize
