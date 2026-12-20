param(
    [switch]$Build
)

# 在 pc0 上执行：通过 ssh 驱动 pc1（WSL2）里的 docker compose。
# 引号在 ssh -> cmd -> wsl 这条链上会被吃掉，所以远端命令一律不带引号。

$ErrorActionPreference = "Stop"
$compose = "/home/hyj/kaoyan/server/docker-compose.yml"

if ($Build) {
    ssh pc1 "wsl -d Ubuntu-24.04 -e docker compose -f $compose build"
    if ($LASTEXITCODE -ne 0) {
        throw "服务器镜像构建失败"
    }
}

ssh pc1 "wsl -d Ubuntu-24.04 -e docker compose -f $compose up -d"
if ($LASTEXITCODE -ne 0) {
    throw "服务器服务启动失败"
}

Write-Host "已启动，等待健康检查收敛（flink-storage-init 跑完 Exited(0) 属正常）"
ssh pc1 "wsl -d Ubuntu-24.04 -e docker compose -f $compose ps"
