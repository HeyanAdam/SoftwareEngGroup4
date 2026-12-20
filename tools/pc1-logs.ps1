<#
查看 pc1（服务器）日志：网关 systemd、模型容器、Ollama、Milvus、迁入的中间件与后端。

用法：
  pwsh -File tools\pc1-logs.ps1                              # 网关最近 100 行
  pwsh -File tools\pc1-logs.ps1 -Target llm-text             # 8B 文本模型容器
  pwsh -File tools\pc1-logs.ps1 -Target gateway -Follow      # 实时跟随（Ctrl+C 退出）
  pwsh -File tools\pc1-logs.ps1 -Target gateway -Since -10min
  pwsh -File tools\pc1-logs.ps1 -Target backend -ErrorsOnly  # 只看报错行
  pwsh -File tools\pc1-logs.ps1 -Target vision -Follow       # 识图 / 转写服务

说明：
  - 走 ssh pc1 + wsl 跳板，只读，不改服务器状态。
  - 模型容器日志主要写在 stderr，脚本已把 stderr 合并输出。
  - -Since 的写法两种日志不同：journalctl 用 -10min/1h，docker 用 10m/1h。
  - 识图已改用 PaddleOCR（kaoyan-vision），原 llm-vl 视觉模型已下线。
#>
param(
    [ValidateSet('gateway', 'llm-text', 'embed', 'milvus',
        'backend', 'vision', 'es', 'kafka', 'flink')]
    [string]$Target = 'gateway',
    [int]$Tail = 100,
    [string]$Since,
    [switch]$Follow,
    [switch]$ErrorsOnly
)

try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch {}

$sshHost = 'pc1'
$distro  = 'Ubuntu-24.04'

$targets = @{
    'gateway'  = @{ Kind = 'journal'; Unit = 'llm-gateway' }
    'llm-text' = @{ Kind = 'docker';  Container = 'llm-text' }
    'embed'    = @{ Kind = 'docker';  Container = 'kaoyan-embed' }
    'milvus'   = @{ Kind = 'docker';  Container = 'milvus-standalone-1' }
    'backend'  = @{ Kind = 'docker';  Container = 'kaoyan-backend' }
    'vision'   = @{ Kind = 'docker';  Container = 'kaoyan-vision' }
    'es'       = @{ Kind = 'docker';  Container = 'kaoyan-elasticsearch' }
    'kafka'    = @{ Kind = 'docker';  Container = 'kaoyan-kafka' }
    'flink'    = @{ Kind = 'docker';  Container = 'kaoyan-flink-jobmanager' }
}

$t = $targets[$Target]
if ($t.Kind -eq 'journal') {
    $remoteArgs = @('journalctl', '-u', $t.Unit, '-n', "$Tail")
    if ($Since) { $remoteArgs += "--since=$Since" }
    if ($Follow) { $remoteArgs += '-f' } else { $remoteArgs += '--no-pager' }
    $label = "journalctl -u $($t.Unit)"
} else {
    $remoteArgs = @('docker', 'logs', '--tail', "$Tail")
    if ($Since) { $remoteArgs += '--since', $Since }
    if ($Follow) { $remoteArgs += '-f' }
    $remoteArgs += $t.Container
    $label = "docker logs $($t.Container)"
}

$remote = "wsl -d $distro -e " + ($remoteArgs -join ' ')
Write-Host "==> $label  （ssh $sshHost）" -ForegroundColor Cyan

$lines = & ssh $sshHost $remote 2>&1 |
    ForEach-Object { $_.ToString() } |
    Where-Object { $_ -notmatch 'post-quantum key exchange|store now, decrypt later|may need to be upgraded' }

if ($ErrorsOnly) {
    $lines = $lines | Select-String -Pattern 'error|exception|fail|timeout|refused|500|traceback|oom' -CaseSensitive:$false |
        ForEach-Object { $_.Line }
}

$lines

if ($LASTEXITCODE -ne 0 -and -not $Follow) {
    Write-Host "`nssh 执行失败（退出码 $LASTEXITCODE）。先确认能连通：ssh $sshHost "wsl -d $distro -e docker ps"" -ForegroundColor Yellow
}
