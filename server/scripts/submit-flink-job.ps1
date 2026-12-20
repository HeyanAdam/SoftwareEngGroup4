param(
    [switch]$SkipBuild
)

# 幂等提交 Flink 实时画像作业。jar 在 pc0 构建（pc0 有 maven，WSL 里没有），
# 经 scp 落到 pc1 宿主，再用 docker cp 送进 jobmanager。

$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$jobDir = Join-Path $repoRoot "stream-jobs\realtime-recommendation"
$jarPath = Join-Path $jobDir "target\realtime-recommendation.jar"
$jobName = "kaoyan-realtime-recommendation-profile"

if (-not $SkipBuild) {
    Push-Location $jobDir
    try {
        mvn -B clean package
        if ($LASTEXITCODE -ne 0) {
            throw "Flink 作业构建失败"
        }
    }
    finally {
        Pop-Location
    }
}

if (-not (Test-Path -LiteralPath $jarPath)) {
    throw "未找到 Flink JAR：$jarPath"
}

function Get-FlinkJobs {
    $raw = ssh pc1 "wsl -d Ubuntu-24.04 -e docker exec kaoyan-flink-jobmanager wget -qO- http://localhost:8081/jobs/overview"
    if ($LASTEXITCODE -ne 0 -or -not $raw) {
        return @()
    }
    $json = ($raw -join "") -replace "`0", ""
    return @((($json | ConvertFrom-Json).jobs))
}

$existing = @(Get-FlinkJobs | Where-Object {
    $_.name -eq $jobName -and $_.state -in @("RUNNING", "INITIALIZING", "RESTARTING")
})
if ($existing.Count -gt 0) {
    Write-Host "作业已在运行，无需重复提交："
    $existing | Select-Object name, state, jid | Format-Table -AutoSize
    exit 0
}

scp $jarPath pc1:realtime-recommendation.jar
if ($LASTEXITCODE -ne 0) {
    throw "上传 Flink JAR 失败"
}

ssh pc1 "wsl -d Ubuntu-24.04 -e docker cp /mnt/c/Users/hyj/realtime-recommendation.jar kaoyan-flink-jobmanager:/tmp/realtime-recommendation.jar"
if ($LASTEXITCODE -ne 0) {
    throw "复制 JAR 进 jobmanager 失败"
}

ssh pc1 "wsl -d Ubuntu-24.04 -e docker exec kaoyan-flink-jobmanager flink run -d /tmp/realtime-recommendation.jar"
if ($LASTEXITCODE -ne 0) {
    throw "提交 Flink 作业失败"
}

$deadline = (Get-Date).AddSeconds(45)
$running = @()
do {
    Start-Sleep -Seconds 2
    $running = @(Get-FlinkJobs | Where-Object { $_.name -eq $jobName -and $_.state -eq "RUNNING" })
} while ($running.Count -eq 0 -and (Get-Date) -lt $deadline)

if ($running.Count -eq 0) {
    throw "作业未在 45 秒内进入 RUNNING，请检查 Flink 日志"
}

Write-Host "作业已运行："
$running | Select-Object name, state, jid | Format-Table -AutoSize
