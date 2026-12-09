# 启动本地识别服务（所有缓存都落在 D 盘，不写 C 盘）
# 用法：右键“使用 PowerShell 运行”，或  pwsh -File D:\SoftwareEngGroup4-latest\vision-service\start-service.ps1
$ErrorActionPreference = 'Stop'
$root = 'D:\SoftwareEngGroup4-latest\vision-service'

# 模型、pip、huggingface 缓存全部指到 D 盘
$env:PADDLE_PDX_CACHE_HOME = "$root\.paddle-cache"
$env:MODELSCOPE_CACHE      = "$root\.model-cache"
$env:HF_HOME               = "$root\.hf-cache"
$env:PIP_CACHE_DIR         = "$root\.pipcache"
$env:PYTHONUTF8            = '1'

& "$root\.venv\Scripts\python.exe" -m uvicorn app:app --host 127.0.0.1 --port 8300 --app-dir $root