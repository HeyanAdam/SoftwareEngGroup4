param(
    [string]$Service = ""
)

$ErrorActionPreference = "Stop"
$compose = "/home/hyj/kaoyan/server/docker-compose.yml"

if ($Service) {
    ssh pc1 "wsl -d Ubuntu-24.04 -e docker compose -f $compose stop $Service"
}
else {
    ssh pc1 "wsl -d Ubuntu-24.04 -e docker compose -f $compose stop"
}

if ($LASTEXITCODE -ne 0) {
    throw "停止失败"
}

Write-Host "已停止（数据卷保留；pc1 上原有的模型 / Ollama / Milvus 容器不受影响）"
