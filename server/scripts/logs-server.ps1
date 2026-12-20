param(
    [string]$Service = "kaoyan-backend",
    [int]$Tail = 200
)

$ErrorActionPreference = "Stop"

ssh pc1 "wsl -d Ubuntu-24.04 -e docker logs --tail $Tail $Service"
if ($LASTEXITCODE -ne 0) {
    throw "读取日志失败：$Service"
}
