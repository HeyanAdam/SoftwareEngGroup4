# 3.13 与 pc0 上跑通的 .venv 对齐：av 19.1.0 要求 Python >=3.12，3.11 装不上
FROM python:3.13-slim-bookworm

# 国内网络下 deb.debian.org / files.pythonhosted.org 会慢到装不动；PyPI 源尤其要注意：
# 实测阿里云对 HTTP/1.1（pip 唯一支持的协议）限速到 ~68 kB/s，而 HTTP/2 有 1.27 MB/s，
# 所以默认走华为云（HTTP/1.1 实测 16.8 MB/s）。要换源用 --build-arg 覆盖。
ARG DEBIAN_MIRROR=mirrors.aliyun.com
ARG PIP_INDEX_URL=https://repo.huaweicloud.com/repository/pypi/simple/

WORKDIR /app

# cv2 / oneDNN 的运行期系统库；curl 给 healthcheck 用
RUN (sed -i -e "s|deb.debian.org|${DEBIAN_MIRROR}|g" -e "s|security.debian.org|${DEBIAN_MIRROR}|g" \
        /etc/apt/sources.list.d/debian.sources 2>/dev/null; \
     sed -i -e "s|deb.debian.org|${DEBIAN_MIRROR}|g" -e "s|security.debian.org|${DEBIAN_MIRROR}|g" \
        /etc/apt/sources.list 2>/dev/null); true \
    && apt-get update \
    && apt-get install -y --no-install-recommends libgl1 libglib2.0-0 libgomp1 curl \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.docker.txt ./
RUN pip install --no-cache-dir -i ${PIP_INDEX_URL} -r requirements.docker.txt

COPY app.py knowledge-points.json ./

# 模型缓存统一挂到 /models，避免每次重建镜像重新下载；
# PADDLE_PDX_ENABLE_MKLDNN_BYDEFAULT=0 是 CPU 上 oneDNN 的崩溃规避，先保守沿用。
ENV PADDLE_PDX_CACHE_HOME=/models/paddlex \
    MODELSCOPE_CACHE=/models/modelscope \
    HF_HOME=/models/hf \
    WHISPER_MODEL_DIR=/models/whisper \
    PYTHONUTF8=1 \
    PADDLE_PDX_ENABLE_MKLDNN_BYDEFAULT=0

EXPOSE 8300
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=5 \
    CMD curl -fsS http://127.0.0.1:8300/health || exit 1

CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8300"]
