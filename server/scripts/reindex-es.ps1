param(
    [Parameter(Mandatory = $true)]
    [string]$Token,
    [string]$BaseUrl = "https://100.97.249.103:8443"
)

# 重建 ES 索引。顺序固定：先 search 再 schools，
# 反过来会因读写别名已存在而报 invalid_alias_name_exception。

$ErrorActionPreference = "Stop"
$headers = @{ Authorization = "Bearer $Token" }

foreach ($path in @("/api/v1/admin/search/reindex", "/api/v1/admin/schools/reindex")) {
    Write-Host "POST $path"
    Invoke-RestMethod -Method Post -Uri "$BaseUrl$path" -Headers $headers -TimeoutSec 300
}

Write-Host "完成。核对别名：四个读写别名齐全，且没有误建的实体索引。"
