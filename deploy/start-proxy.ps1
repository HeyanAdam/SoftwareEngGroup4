param(
    [switch]$Recreate
)

# 代理服务器（pc0）入口：只起 nginx，后端与中间件都在服务器（pc1）。
# 站点配置走模板挂载，改上游地址或换证书都不需要重建镜像。

$ErrorActionPreference = "Stop"
$composeFile = Join-Path $PSScriptRoot "docker-compose.proxy.yml"
$certDir = Join-Path $PSScriptRoot "certs"

foreach ($file in @("kaoyan.crt", "kaoyan.key")) {
    if (-not (Test-Path -LiteralPath (Join-Path $certDir $file))) {
        throw "缺少证书 $file。生成方式见 deploy/README.md 的「443 自签证书」一节。"
    }
}

$composeArgs = @("compose", "-f", $composeFile, "up", "-d")
if ($Recreate) {
    $composeArgs += "--force-recreate"
}
& docker @composeArgs
if ($LASTEXITCODE -ne 0) {
    throw "代理 nginx 启动失败"
}

$httpsPort = "8443"
$envFile = Join-Path $PSScriptRoot ".env"
if (Test-Path -LiteralPath $envFile) {
    $match = Select-String -Path $envFile -Pattern '^NGINX_HTTPS_PORT=(.+)$' | Select-Object -First 1
    if ($match) {
        $httpsPort = $match.Matches[0].Groups[1].Value.Trim()
    }
}

Write-Host "入口：https://100.97.249.103:$httpsPort （明文回滚通道 http://localhost:8180）"
