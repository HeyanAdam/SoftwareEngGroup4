# 启动本地识别服务（所有缓存都落在 D 盘，不写 C 盘）
# 【仅回滚用】正式部署里识图服务跑在服务器（pc1）的 kaoyan-vision 容器中，
# 走 server\scripts\start-server.ps1；本脚本只在 pc0 回滚或本地调试时使用。
# 用法：右键“使用 PowerShell 运行”，或  pwsh -File <仓库>\vision-service\start-service.ps1
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot

# 模型、pip、huggingface 缓存全部指到 D 盘
$env:PADDLE_PDX_CACHE_HOME = "$root\.paddle-cache"
$env:MODELSCOPE_CACHE      = "$root\.model-cache"
$env:HF_HOME               = "$root\.hf-cache"
$env:PIP_CACHE_DIR         = "$root\.pipcache"
$env:PYTHONUTF8            = '1'
# paddlepaddle 3.3.1 的 PIR 执行器在 Windows CPU 上跑 oneDNN 指令会抛
# ConvertPirAttribute2RuntimeAttribute not support，这里让 paddlex 默认用 paddle 模式
$env:PADDLE_PDX_ENABLE_MKLDNN_BYDEFAULT = '0'

# 音频转写（/transcribe，faster-whisper）——不设也能跑，服务内有同样默认值
# WHISPER_MODEL_SIZE=small  WHISPER_COMPUTE_TYPE=int8（CPU 足够；有 NVIDIA GPU 可改 float16）
$env:WHISPER_MODEL_DIR = "$root\.whisper-cache"
# HuggingFace 下载模型慢/不通时，取消下一行注释走国内镜像
# $env:HF_ENDPOINT = 'https://hf-mirror.com'

& "$root\.venv\Scripts\python.exe" -m uvicorn app:app --host 127.0.0.1 --port 8300 --app-dir $root