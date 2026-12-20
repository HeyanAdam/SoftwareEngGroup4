# 服务器（pc1）只读体检：内存余量、容器状态、模型网关。
# 在 pc0 上执行，不改动任何远端状态。

$ErrorActionPreference = "Stop"

Write-Host "== WSL 内存 =="
$free = ssh pc1 "wsl -d Ubuntu-24.04 -e free -m"
$free
$memLine = @($free) | Where-Object { $_ -match "^Mem:" } | Select-Object -First 1
if ($memLine) {
    $cols = ($memLine -split "\s+") | Where-Object { $_ }
    $available = [int]$cols[6]
    if ($available -lt 2048) {
        Write-Warning "可用内存仅 $available MB，低于 2 GiB 验收线；按需降配（先降 ES 堆，再降 Flink TM）"
    }
    else {
        Write-Host "可用内存 $available MB，满足 >= 2048 MB 验收线"
    }
}

Write-Host "`n== 容器内存 =="
ssh pc1 "wsl -d Ubuntu-24.04 -e docker stats --no-stream"

Write-Host "`n== 容器状态 =="
ssh pc1 "wsl -d Ubuntu-24.04 -e docker ps -a"

Write-Host "`n== 模型网关 =="
try {
    $health = Invoke-RestMethod -Uri "http://100.79.66.54:8090/health" -TimeoutSec 5
    Write-Host "current=$($health.current) ok=$($health.ok)"
}
catch {
    Write-Warning "网关 /health 不可达：$($_.Exception.Message)"
}
