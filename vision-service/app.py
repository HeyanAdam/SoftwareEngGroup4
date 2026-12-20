"""
408 题目图片识别服务（本地，不训练模型）

链路：图片 -> PaddleOCR 取文字 -> 关键词/知识点词典匹配 -> 科目 + 知识点 + 置信度

对外只暴露一个接口：
    POST /recognize  multipart/form-data  file=<图片>
返回（与后端 QuestionVisionClient.Recognition 字段一致）：
    {
      "subject": "计算机网络",
      "questionText": "题干文本",
      "formulas": ["..."],
      "options": [{"key": "A", "text": "..."}],
      "knowledgePoints": ["网络层", "数据链路层"],
      "confidence": 0.82
    }

识别不出文字时返回 422 + {"detail": "..."}，后端按不可重试失败处理。

另提供本地音频转写接口（faster-whisper，CPU int8 即可跑）：
    POST /transcribe  multipart/form-data  file=<音频>
返回（与后端 LocalTranscribeClient 契约一致）：
    {
      "text": "全文",
      "charCount": 123,
      "durationSeconds": 45.6,
      "segments": [{"start": 0, "end": 1500, "text": "..."}]   # start/end 为毫秒
    }
安全约束：只接受上传文件（不收 URL，防 SSRF）；大小 ≤200MB；扩展名/contentType 白名单。
"""

from __future__ import annotations

import io
import json
import logging
import os
import re
import tempfile
import threading
from pathlib import Path
from typing import Any

import numpy as np
import httpx
from fastapi import FastAPI, File, HTTPException, UploadFile
from PIL import Image
from starlette.concurrency import run_in_threadpool

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
log = logging.getLogger("vision")

BASE_DIR = Path(__file__).resolve().parent
DICT_PATH = BASE_DIR / "knowledge-points.json"

# 知识点 code 前缀 -> 科目中文名
SUBJECT_BY_PREFIX = {
    "DS": "数据结构",
    "CO": "计算机组成原理",
    "OS": "操作系统",
    "CN": "计算机网络",
}
FALLBACK_SUBJECT = "其他"

# 题干里出现这些词，即使没命中知识点也能兜住科目（防止 OCR 掉字导致科目跑偏）
SUBJECT_KEYWORDS = {
    "数据结构": [
        "线性表", "链表", "栈", "队列", "二叉树", "红黑树", "平衡树", "哈夫曼", "图", "邻接",
        "深度优先", "广度优先", "拓扑排序", "最短路径", "哈希", "查找", "排序", "时间复杂度",
    ],
    "计算机组成原理": [
        "Cache", "cache", "主存", "寄存器", "指令", "寻址", "流水线", "冒险", "总线", "中断",
        "DMA", "浮点", "补码", "原码", "CPU", "存储器", "磁盘", "RAID", "CPI", "MIPS",
    ],
    "操作系统": [
        "进程", "线程", "调度", "信号量", "PV操作", "互斥", "同步", "死锁", "银行家算法",
        "分页", "分段", "页面置换", "虚拟内存", "缺页", "文件系统", "inode", "磁盘调度", "管程",
    ],
    "计算机网络": [
        "TCP", "UDP", "IP", "子网", "路由", "交换机", "路由器", "以太网", "CSMA", "ARP",
        "DNS", "HTTP", "HTTPS", "拥塞", "三次握手", "四次挥手", "滑动窗口", "VLAN", "OSPF",
        "RIP", "NAT", "网络规划", "综合布线", "网络中心", "拓扑", "带宽", "吞吐量", "波特率",
    ],
}


def load_dictionary() -> list[dict[str, Any]]:
    with DICT_PATH.open(encoding="utf-8") as fp:
        raw = json.load(fp)
    dictionary = []
    for item in raw:
        code = str(item.get("code", ""))
        prefix = code.split("_")[2] if code.count("_") >= 2 else ""
        name = str(item.get("name", "")).strip()
        terms = {name} | {str(a).strip() for a in item.get("aliases", []) if str(a).strip()}
        dictionary.append(
            {
                "name": name,
                "subject": SUBJECT_BY_PREFIX.get(prefix, FALLBACK_SUBJECT),
                "terms": [t for t in terms if len(t) >= 2],
            }
        )
    log.info("已加载知识点 %d 个", len(dictionary))
    return dictionary


DICTIONARY = load_dictionary()

app = FastAPI(title="408 题目识别服务", version="1.0.0")

_ocr_engine: Any = None
_ocr_lock = threading.Lock()


def get_ocr() -> Any:
    """PaddleOCR 首次加载约 5–10 秒，之后常驻内存；模型缓存在项目目录，不写系统盘。"""
    global _ocr_engine
    if _ocr_engine is None:
        with _ocr_lock:
            if _ocr_engine is None:
                from paddleocr import PaddleOCR

                cache_dir = BASE_DIR / ".paddle-cache"
                cache_dir.mkdir(exist_ok=True)
                try:
                    engine = PaddleOCR(
                        lang="ch",
                        use_doc_orientation_classify=False,
                        use_doc_unwarping=False,
                        use_textline_orientation=False,
                    )
                except TypeError:
                    # 兼容 2.x 参数名
                    engine = PaddleOCR(use_angle_cls=False, lang="ch", show_log=False)
                _ocr_engine = engine
                log.info("PaddleOCR 初始化完成")
    return _ocr_engine


# ---------------------------------------------------------------------------
# 音频转写（faster-whisper）：懒加载 + 线程安全，仿 get_ocr() 模式
# ---------------------------------------------------------------------------

WHISPER_MODEL_SIZE = os.environ.get("WHISPER_MODEL_SIZE", "small")
WHISPER_COMPUTE_TYPE = os.environ.get("WHISPER_COMPUTE_TYPE", "int8")
WHISPER_MODEL_DIR = Path(os.environ.get("WHISPER_MODEL_DIR", str(BASE_DIR / ".whisper-cache")))

MAX_AUDIO_BYTES = 200 * 1024 * 1024  # 200MB
ALLOWED_AUDIO_EXTENSIONS = {".webm", ".mp4", ".wav", ".m4a", ".mov", ".ogg", ".mp3"}
ALLOWED_AUDIO_CONTENT_TYPES = {
    "audio/webm", "video/webm",
    "audio/mp4", "video/mp4",
    "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave",
    "audio/m4a", "audio/x-m4a",
    "audio/ogg", "video/ogg", "application/ogg",
    "audio/mpeg", "audio/mp3",
    "video/quicktime",
}
# curl 等客户端可能不带/乱带 contentType，这类通用值不作为拒绝依据（扩展名仍必须在白名单内）
GENERIC_CONTENT_TYPES = {"", "application/octet-stream"}

_whisper_model: Any = None
_whisper_lock = threading.Lock()
_whisper_error: str | None = None


def get_whisper() -> Any:
    """WhisperModel 懒加载：首次调用会下载/加载模型（small int8 约几百 MB），之后常驻内存。

    模型缓存在 WHISPER_MODEL_DIR（默认服务目录下 .whisper-cache），不写系统盘。
    加载失败不缓存失败状态之外的东西，下次请求会重试；/health 通过 _whisper_error 反映。
    """
    global _whisper_model, _whisper_error
    if _whisper_model is None:
        with _whisper_lock:
            if _whisper_model is None:
                from faster_whisper import WhisperModel

                WHISPER_MODEL_DIR.mkdir(parents=True, exist_ok=True)
                try:
                    model = WhisperModel(
                        WHISPER_MODEL_SIZE,
                        device="auto",  # 有 CUDA 用 GPU，否则 CPU
                        compute_type=WHISPER_COMPUTE_TYPE,
                        download_root=str(WHISPER_MODEL_DIR),
                    )
                except Exception:
                    # 只记异常类名用于 /health 展示，绝不把堆栈/内部路径透给客户端
                    _whisper_error = "load_failed"
                    log.exception("Whisper 模型加载失败（size=%s compute=%s dir=%s）",
                                  WHISPER_MODEL_SIZE, WHISPER_COMPUTE_TYPE, WHISPER_MODEL_DIR)
                    raise HTTPException(status_code=503, detail="语音转写模型未就绪，请稍后重试或检查模型缓存目录")
                _whisper_model = model
                _whisper_error = None
                log.info("Whisper 初始化完成 size=%s compute=%s dir=%s",
                         WHISPER_MODEL_SIZE, WHISPER_COMPUTE_TYPE, WHISPER_MODEL_DIR)
    return _whisper_model


def _decode_audio_16k(audio_path: Path) -> np.ndarray:
    """用 PyAV 解码为 16kHz 单声道 float32。

    不走 faster_whisper.audio.decode_audio：它调用 av.open(..., metadata_errors="ignore")，
    而 PyAV 19 已移除该参数，直接传路径会 TypeError。
    """
    import av
    from av.audio.resampler import AudioResampler

    resampler = AudioResampler(format="flt", layout="mono", rate=16000)
    chunks: list[np.ndarray] = []
    with av.open(str(audio_path)) as container:
        if not container.streams.audio:
            raise ValueError("no audio stream")
        for frame in container.decode(container.streams.audio[0]):
            for out in resampler.resample(frame):
                chunks.append(out.to_ndarray().reshape(-1))
    for out in resampler.resample(None):
        chunks.append(out.to_ndarray().reshape(-1))
    if not chunks:
        raise ValueError("empty audio")
    return np.concatenate(chunks).astype(np.float32)


def _transcribe_path(model: Any, audio_path: Path) -> dict[str, Any]:
    """同步转写（放线程池里跑），language=None 让 whisper 自动检测（中文场景为主）。"""
    try:
        audio = _decode_audio_16k(audio_path)
        segments_iter, info = model.transcribe(audio, language=None, vad_filter=True)
        segments: list[dict[str, Any]] = []
        pieces: list[str] = []
        for seg in segments_iter:
            text = (seg.text or "").strip()
            segments.append({
                "start": int(round(seg.start * 1000)),
                "end": int(round(seg.end * 1000)),
                "text": text,
            })
            if text:
                pieces.append(text)
    except HTTPException:
        raise
    except Exception:
        # 文件损坏 / 解码失败等，统一 400，不泄漏堆栈
        log.exception("音频转写失败 path=%s", audio_path.name)
        raise HTTPException(status_code=400, detail="音频解码或转写失败，请确认文件未损坏且格式受支持")

    full_text = "".join(pieces)
    duration = float(getattr(info, "duration", 0.0) or 0.0)
    # 转写为空（静音）是合法结果：返回 text=""、segments=[]，由后端判定失败
    return {
        "text": full_text,
        "charCount": len(re.sub(r"\s+", "", full_text)),
        "durationSeconds": duration,
        "segments": segments,
    }


@app.post("/transcribe")
async def transcribe(file: UploadFile = File(...)) -> dict[str, Any]:
    """本地音频转写：multipart/form-data 字段名 file（与后端 LocalTranscribeClient 对齐）。

    安全：只接受上传文件，绝不接受 URL 参数（防 SSRF）；≤200MB；扩展名/contentType 白名单；
    临时文件 tempfile 落盘，finally 必删。
    """
    filename = file.filename or ""
    ext = Path(filename).suffix.lower()
    content_type = (file.content_type or "").split(";")[0].strip().lower()

    if ext not in ALLOWED_AUDIO_EXTENSIONS:
        raise HTTPException(
            status_code=400,
            detail=f"不支持的音频扩展名：{ext or '(无)'}，仅支持 {'/'.join(sorted(ALLOWED_AUDIO_EXTENSIONS))}",
        )
    if content_type not in ALLOWED_AUDIO_CONTENT_TYPES | GENERIC_CONTENT_TYPES:
        raise HTTPException(status_code=400, detail=f"不支持的音频 contentType：{content_type}")

    tmp_path: Path | None = None
    try:
        with tempfile.NamedTemporaryFile(prefix="vs-audio-", suffix=ext, delete=False) as tmp:
            tmp_path = Path(tmp.name)
            total = 0
            while chunk := await file.read(1024 * 1024):
                total += len(chunk)
                if total > MAX_AUDIO_BYTES:
                    raise HTTPException(status_code=400, detail="音频文件超过 200MB 限制")
                tmp.write(chunk)
        if total == 0:
            raise HTTPException(status_code=400, detail="音频文件为空")

        # 模型加载（可能触发下载）和转写都是重 CPU/IO 操作，全部放线程池，避免阻塞事件循环
        model = await run_in_threadpool(get_whisper)
        result = await run_in_threadpool(_transcribe_path, model, tmp_path)
        log.info("转写完成 duration=%.2fs segments=%d charCount=%d",
                 result["durationSeconds"], len(result["segments"]), result["charCount"])
        return result
    finally:
        if tmp_path is not None:
            tmp_path.unlink(missing_ok=True)


def run_ocr(image_bytes: bytes) -> tuple[list[str], list[float]]:
    """返回按行文字及其模型识别分数，兼容 PaddleOCR 2.x / 3.x。"""
    image = Image.open(io.BytesIO(image_bytes)).convert("RGB")
    array = np.array(image)
    ocr = get_ocr()
    lines: list[str] = []
    kept_scores: list[float] = []

    if hasattr(ocr, "predict"):
        results = ocr.predict(array)
        for page in results or []:
            data = getattr(page, "json", None)
            payload = data.get("res", data) if isinstance(data, dict) else {}
            texts = payload.get("rec_texts") or []
            scores = payload.get("rec_scores") or []
            for index, text in enumerate(texts):
                score = float(scores[index]) if index < len(scores) else 1.0
                if score >= 0.5 and str(text).strip():
                    lines.append(str(text).strip())
                    kept_scores.append(score)
    else:
        results = ocr.ocr(array, cls=False)
        for page in results or []:
            for row in page or []:
                if not row or len(row) < 2:
                    continue
                content, score = row[1][0], float(row[1][1])
                if score >= 0.5 and str(content).strip():
                    lines.append(str(content).strip())
                    kept_scores.append(score)
    return lines, kept_scores


def normalize(text: str) -> str:
    return re.sub(r"\s+", "", text).upper()


def score_knowledge_points(text: str) -> list[tuple[dict[str, Any], float]]:
    """按词条命中打分：长词权重更高，避免「栈」这种短词盖过「栈和队列」。"""
    packed = normalize(text)
    scored: list[tuple[dict[str, Any], float]] = []
    for item in DICTIONARY:
        score = 0.0
        for term in item["terms"]:
            key = normalize(term)
            if not key:
                continue
            hits = packed.count(key)
            if hits:
                score += hits * (1.0 + len(key) / 6.0)
        if score > 0:
            scored.append((item, score))
    scored.sort(key=lambda pair: pair[1], reverse=True)
    return scored


def detect_subject(text: str, scored: list[tuple[dict[str, Any], float]]) -> tuple[str, float]:
    """先按命中的知识点投票，票数相同再按关键词补充，最后兜底「其他」。"""
    votes: dict[str, float] = {}
    for item, score in scored[:5]:
        votes[item["subject"]] = votes.get(item["subject"], 0.0) + score
    for subject, words in SUBJECT_KEYWORDS.items():
        hits = sum(1 for word in words if word in text or word.upper() in text.upper())
        if hits:
            votes[subject] = votes.get(subject, 0.0) + hits * 0.6
    if not votes:
        return FALLBACK_SUBJECT, 0.0
    subject = max(votes, key=lambda key: votes[key])
    return subject, votes[subject]


def extract_options(lines: list[str]) -> list[dict[str, str]]:
    options: list[dict[str, str]] = []
    pattern = re.compile(r"^\s*([A-Da-d])[\s.、．:：)）]\s*(.+)$")
    for line in lines:
        match = pattern.match(line)
        if match:
            options.append({"key": match.group(1).upper(), "text": match.group(2).strip()})
    # 同标号只保留第一次出现，避免题干正文里的 A. 误判
    unique: dict[str, dict[str, str]] = {}
    for option in options:
        unique.setdefault(option["key"], option)
    return [unique[key] for key in sorted(unique)]


def extract_formulas(lines: list[str]) -> list[str]:
    formulas: list[str] = []
    for line in lines:
        for token in re.findall(r"[A-Za-z0-9_^{}()（）+\-*/=<>≤≥×÷\.\s]{6,60}", line):
            token = token.strip()
            if ("=" in token or "≤" in token or "≥" in token) and token not in formulas:
                formulas.append(token)
    return formulas[:6]


def build_confidence(base_score: float, subject_score: float, line_count: int,
                     ocr_quality: float) -> float:
    """综合 OCR 识别分数与知识点命中情况；任一环节把握低都会限制最终结果。"""
    if base_score <= 0:
        return 0.45
    keyword_confidence = 0.5 + min(0.3, base_score / 12.0) + min(0.15, subject_score / 6.0)
    if line_count <= 2:
        keyword_confidence -= 0.1
    # 知识点分数只能说明“像这个科目”，不能越过 PaddleOCR 自身给出的识别把握。
    ocr_cap = 0.55 + max(0.0, min(1.0, ocr_quality)) * 0.4
    return round(max(0.3, min(0.95, keyword_confidence, ocr_cap)), 2)


@app.get("/health")
def health() -> dict[str, str]:
    # whisper 状态只是附加信息：未加载/加载失败都不影响 status=ok（PaddleOCR 主功能优先）
    if _whisper_model is not None:
        whisper_state = "ready"
    elif _whisper_error:
        whisper_state = f"error({_whisper_error})"
    else:
        whisper_state = "not_loaded"
    return {
        "status": "ok",
        "knowledgePoints": str(len(DICTIONARY)),
        "whisper": whisper_state,
    }


@app.post("/recognize")
async def recognize(file: UploadFile = File(...)) -> dict[str, Any]:
    """主入口：multipart/form-data 直接上传图片二进制。

    Java 后端从 MinIO 读字节后走这里，不依赖 Python 能否访问 MinIO 地址。
    """
    image_bytes = await file.read()
    if not image_bytes:
        raise HTTPException(status_code=422, detail="图片为空，请重新上传")
    return recognize_bytes(image_bytes)


@app.post("/recognize-url")
async def recognize_url(payload: dict[str, str]) -> dict[str, Any]:
    """备用入口：传图片 URL 让服务自己下载，仅用于 curl 调试或分机器部署。"""
    url = (payload or {}).get("imageUrl", "").strip()
    if not url:
        raise HTTPException(status_code=422, detail="缺少 imageUrl")
    try:
        # 必须用异步客户端：同步 requests 会阻塞事件循环，服务调自己会直接超时
        async with httpx.AsyncClient(timeout=20, follow_redirects=True) as client:
            response = await client.get(url)
            response.raise_for_status()
    except Exception as exc:
        raise HTTPException(status_code=503, detail=f"图片下载失败：{exc}") from exc
    return recognize_bytes(response.content)


def recognize_bytes(image_bytes: bytes) -> dict[str, Any]:
    try:
        lines, ocr_scores = run_ocr(image_bytes)
    except HTTPException:
        raise
    except Exception as exc:  # OCR 内部异常按可重试处理
        log.exception("OCR 失败")
        raise HTTPException(status_code=503, detail=f"识别服务异常：{exc}") from exc

    text = "\n".join(lines).strip()
    if len(re.sub(r"\s+", "", text)) < 6:
        raise HTTPException(status_code=422, detail="未识别到题目文字，请上传更清晰的照片")

    scored = score_knowledge_points(text)
    subject, subject_score = detect_subject(text, scored)
    knowledge_points = [item["name"] for item, _ in scored[:3]]
    top_score = scored[0][1] if scored else 0.0
    ocr_quality = sum(ocr_scores) / len(ocr_scores) if ocr_scores else 0.5
    confidence = build_confidence(top_score, subject_score, len(lines), ocr_quality)

    result = {
        "subject": subject,
        "questionText": text[:4000],
        "formulas": extract_formulas(lines),
        "options": extract_options(lines),
        "knowledgePoints": knowledge_points,
        "confidence": confidence,
        "ocrConfidence": round(ocr_quality, 4),
    }
    log.info("识别完成 subject=%s kp=%s confidence=%s ocrConfidence=%.4f",
             subject, knowledge_points, confidence, ocr_quality)
    return result


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host="127.0.0.1", port=8300)
