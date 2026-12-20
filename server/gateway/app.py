import asyncio, os, subprocess
import httpx
from fastapi import FastAPI, Request
from fastapi.responses import StreamingResponse, JSONResponse

app = FastAPI()
_lock = asyncio.Lock()
_current = None
_temporary_inflight = 0

# 常驻模型：平时一直留在显存里；其它模型只临时借用显存，请求收口后立刻还给常驻模型
RESIDENT_MODEL = os.environ.get("RESIDENT_MODEL", "qwen3-8b")

# 只保留文本模型：识图改由 vision-service（PaddleOCR，CPU + 系统内存）承担，
# 不再注册视觉大模型，避免它把常驻的 qwen3-8b 踢出显存。
MODELS = {
    "qwen3-8b": {
        "name": "llm-text", "port": 18000,
        "cmd": ["docker", "run", "-d", "--name", "llm-text", "--restart", "unless-stopped",
                "--gpus", "all",
                "--network", "host", "-v", "/opt/models:/models", "llama-server:cu",
                "-m", "/models/qwen3-8b/Qwen3-8B-Q4_K_M.gguf",
                "-ngl", "28", "-c", "4096", "-fa", "on",
                "--host", "127.0.0.1", "--port", "18000", "--alias", "qwen3-8b"],
    },
}

def vram_used_mb() -> int:
    try:
        out = subprocess.check_output(
            ["nvidia-smi", "--query-gpu=memory.used", "--format=csv,noheader,nounits"],
            stderr=subprocess.DEVNULL)
        return max(int(x) for x in out.split())
    except Exception:
        return 0  # 拿不到显存信息就别把模型切换卡死

VRAM_FREE_MB = int(os.environ.get("VRAM_FREE_MB", "1500"))

def _alive(key) -> bool:
    out = subprocess.run(
        ["docker", "inspect", "-f", "{{.State.Running}}", MODELS[key]["name"]],
        capture_output=True, text=True).stdout.strip()
    return out == "true"

def _healthy(key) -> bool:
    try:
        url = f"http://127.0.0.1:{MODELS[key]['port']}/health"
        return httpx.get(url, timeout=2).status_code == 200
    except Exception:
        return False

async def _stop(key):
    subprocess.run(["docker", "rm", "-f", MODELS[key]["name"]],
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    for _ in range(60):
        if vram_used_mb() < VRAM_FREE_MB:
            return
        await asyncio.sleep(1)
    raise RuntimeError("显存未释放干净")

async def _start(key):
    cfg = MODELS[key]
    # 先清掉同名残留（Exited / Created / 已废弃），否则 docker run 必然报重名
    subprocess.run(["docker", "rm", "-f", cfg["name"]],
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    r = subprocess.run(cfg["cmd"], capture_output=True, text=True)
    if r.returncode != 0:
        raise RuntimeError(f"{key} 启动失败: {r.stderr.strip()[:300]}")
    url = f"http://127.0.0.1:{cfg['port']}/health"
    for _ in range(120):
        try:
            if httpx.get(url, timeout=2).status_code == 200:
                return
        except Exception:
            pass
        await asyncio.sleep(1)
    raise RuntimeError(f"{key} 启动超时")

async def _ensure(key):
    global _current
    if _current == key and _alive(key):
        return
    async with _lock:
        if _current == key and _alive(key):
            return
        if _current and not _alive(_current):
            _current = None
        # 容器已经在跑且健康就直接接管，网关重启不必把显存里的模型再重启一遍
        if _current is None and _alive(key) and _healthy(key):
            _current = key
            print(f"[gateway] 接管已在运行的 {key}", flush=True)
            return
        previous = _current
        if _current:
            await _stop(_current)
            _current = None
        try:
            await _start(key)
        except Exception as e:
            # 同名模型自愈失败时不重复重试同一个模型，只在确实有别的模型可退回时才回滚
            rollback = previous if previous and previous != key else None
            if rollback:
                try:
                    await _start(rollback)
                    _current = rollback
                except Exception:
                    _current = None
            raise RuntimeError(f"{key} 启动失败，已回滚到 {rollback or '无模型'}：{e}")
        _current = key
        print(f"[gateway] 已切换到 {key}", flush=True)

async def _restore_resident():
    try:
        await _ensure(RESIDENT_MODEL)
    except Exception as e:
        print(f"[gateway] 恢复常驻模型 {RESIDENT_MODEL} 失败：{e}", flush=True)

@app.get("/health")
async def health():
    global _current
    if _current and not _alive(_current):
        return {"ok": True, "current": None, "stale": _current}
    if _current is None and _alive(RESIDENT_MODEL) and _healthy(RESIDENT_MODEL):
        _current = RESIDENT_MODEL
    return {"ok": True, "current": _current}

@app.get("/v1/models")
async def models():
    return {"object": "list", "data": [{"id": k, "object": "model"} for k in MODELS]}

@app.post("/v1/chat/completions")
async def chat(request: Request):
    global _temporary_inflight
    body = await request.json()
    key = body.get("model", RESIDENT_MODEL)
    if key not in MODELS:
        return JSONResponse({"error": f"unknown model {key}"}, status_code=400)
    temporary = key != RESIDENT_MODEL
    try:
        await _ensure(key)
    except Exception as e:
        if temporary:
            asyncio.create_task(_restore_resident())
        return JSONResponse({"error": str(e)}, status_code=503)
    if temporary:
        _temporary_inflight += 1
    url = f"http://127.0.0.1:{MODELS[key]['port']}/v1/chat/completions"
    client = httpx.AsyncClient(timeout=None)
    try:
        upstream = await client.send(client.build_request("POST", url, json=body), stream=True)
    except Exception:
        await client.aclose()
        if temporary:
            _temporary_inflight -= 1
            if _temporary_inflight <= 0:
                asyncio.create_task(_restore_resident())
        raise

    async def relay():
        global _temporary_inflight
        try:
            async for chunk in upstream.aiter_raw():
                yield chunk
        finally:
            await upstream.aclose()
            await client.aclose()
            if temporary:
                _temporary_inflight -= 1
                if _temporary_inflight <= 0:
                    asyncio.create_task(_restore_resident())

    return StreamingResponse(
        relay(),
        media_type=upstream.headers.get("content-type", "text/event-stream"),
        headers={"x-accel-buffering": "no", "cache-control": "no-cache"})
