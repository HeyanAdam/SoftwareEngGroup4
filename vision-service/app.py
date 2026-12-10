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
"""

from __future__ import annotations

import io
import json
import logging
import re
from pathlib import Path
from typing import Any

import numpy as np
import httpx
from fastapi import FastAPI, File, HTTPException, UploadFile
from PIL import Image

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


def get_ocr() -> Any:
    """PaddleOCR 首次加载约 5–10 秒，之后常驻内存；模型缓存在项目目录，不写系统盘。"""
    global _ocr_engine
    if _ocr_engine is None:
        from paddleocr import PaddleOCR

        cache_dir = BASE_DIR / ".paddle-cache"
        cache_dir.mkdir(exist_ok=True)
        try:
            _ocr_engine = PaddleOCR(
                lang="ch",
                use_doc_orientation_classify=False,
                use_doc_unwarping=False,
                use_textline_orientation=False,
            )
        except TypeError:
            # 兼容 2.x 参数名
            _ocr_engine = PaddleOCR(use_angle_cls=False, lang="ch", show_log=False)
        log.info("PaddleOCR 初始化完成")
    return _ocr_engine


def run_ocr(image_bytes: bytes) -> list[str]:
    """返回按行文字，尽量兼容 PaddleOCR 2.x / 3.x 两种返回结构。"""
    image = Image.open(io.BytesIO(image_bytes)).convert("RGB")
    array = np.array(image)
    ocr = get_ocr()
    lines: list[str] = []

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
    else:
        results = ocr.ocr(array, cls=False)
        for page in results or []:
            for row in page or []:
                if not row or len(row) < 2:
                    continue
                content, score = row[1][0], float(row[1][1])
                if score >= 0.5 and str(content).strip():
                    lines.append(str(content).strip())
    return lines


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


def build_confidence(base_score: float, subject_score: float, line_count: int) -> float:
    """命中越集中、文字越多，置信度越高；没有命中给 0.45，让前端提示用户核对。"""
    if base_score <= 0:
        return 0.45
    confidence = 0.5 + min(0.3, base_score / 12.0) + min(0.15, subject_score / 6.0)
    if line_count <= 2:
        confidence -= 0.1
    return round(max(0.3, min(0.95, confidence)), 2)


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok", "knowledgePoints": str(len(DICTIONARY))}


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
        lines = run_ocr(image_bytes)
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
    confidence = build_confidence(top_score, subject_score, len(lines))

    result = {
        "subject": subject,
        "questionText": text[:4000],
        "formulas": extract_formulas(lines),
        "options": extract_options(lines),
        "knowledgePoints": knowledge_points,
        "confidence": confidence,
    }
    log.info("识别完成 subject=%s kp=%s confidence=%s", subject, knowledge_points, confidence)
    return result


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host="127.0.0.1", port=8300)
