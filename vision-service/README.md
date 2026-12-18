# 408 题目本地识别服务（vision-service）

不训练任何模型：**PaddleOCR 提字 + 知识点词典匹配出科目/知识点**；另含 **faster-whisper 本地音频转写**（`POST /transcribe`，面试训练录音转文字）。所有依赖、模型缓存都在 D 盘。

## 团队只部署一份，客户端统一调一个地址

- 不需要每位同学或每台手机各装一份模型。把一个 `vision-service` 部署在团队服务器、云主机或最终演示机上，学生端只调用 Java 后端，再由 Java 后端访问该识别服务。
- 多个后端实例不在同一台机器时，通过环境变量 `AI_LOCAL_VISION_URL=http://识别服务主机:8300/recognize` 指向同一服务；默认的 `127.0.0.1` 仅适用于识别服务和 Java 后端同机运行。
- 只有测试或明确展示固定示例时才设置 `AI_VISION_PROVIDER=mock`。正式环境默认使用 `AI_VISION_PROVIDER=local`，识别失败会提示重试，不会把写死样例伪装成 93% 识别结果。
- 手机不能把部署电脑的 `localhost` 当成识别地址。生产环境应由后端通过 HTTPS 访问共享识别服务，并按需限制内网访问和上传大小。

## 目录
```
<仓库>\vision-service\
├─ .venv\                    # Python 3.13 虚拟环境（依赖都在这）
├─ .paddle-cache\            # PaddleOCR 模型缓存（约 100MB，别删）
├─ .whisper-cache\           # faster-whisper 模型缓存（small int8 约 500MB，别删）
├─ knowledge-points.json     # 导出的 408 知识点 + 别名（与 MySQL 同步）
├─ app.py                    # FastAPI 服务
├─ requirements.txt          # 依赖清单（pip install -r requirements.txt）
├─ start-service.ps1         # 启动脚本
└─ service.log / service.err.log
```

## 启动
```powershell
pwsh -File .\vision-service\start-service.ps1
```
启动后访问 http://127.0.0.1:8300/health 应返回 `{"status":"ok","knowledgePoints":"24","whisper":"not_loaded"}`（`whisper` 在首次调用 `/transcribe` 加载模型后变为 `ready`）。

首次识别会加载 PaddleOCR 模型，约 30 秒；之后每张图 1–3 秒。

## 单独测一张图
主入口是**文件上传**（Java 后端走的就是这条，不依赖 Python 能否访问 MinIO）：
```powershell
curl.exe -X POST http://127.0.0.1:8300/recognize -F "file=@D:\某题目截图.png"
```
备用入口 `/recognize-url` 只是调试用（服务自己去下载 URL）：
```powershell
curl.exe -X POST http://127.0.0.1:8300/recognize-url -H "Content-Type: application/json" -d "{\"imageUrl\":\"https://...\"}"
```
返回：
```json
{
  "subject": "计算机网络",
  "questionText": "根据网络规划设计的内容框架……",
  "formulas": [],
  "options": [],
  "knowledgePoints": ["体系结构"],
  "confidence": 0.76,
  "ocrConfidence": 0.93
}
```

## 音频转写 POST /transcribe（faster-whisper，本地跑）
只接受 **multipart 文件上传**（字段名 `file`），**不接受 URL 参数**（防 SSRF）。
限制：≤200MB；扩展名/contentType 白名单 `webm/mp4/wav/m4a/mov/ogg/mp3`。faster-whisper 自带 PyAV（内置 ffmpeg 解码库），可直接解浏览器录的 webm/opus，**无需系统装 ffmpeg**。

```powershell
curl.exe -X POST http://127.0.0.1:8300/transcribe -F "file=@D:\某段录音.webm"
```
返回（与后端 LocalTranscribeClient 契约一致，start/end 为毫秒）：
```json
{
  "text": "全文……",
  "charCount": 123,
  "durationSeconds": 62.4,
  "segments": [{"start": 0, "end": 3520, "text": "……"}]
}
```
- 语言自动检测（中文场景为主），开启 VAD 过滤；**静音/无人声是合法结果**：返回 `text=""`、`segments=[]`，由后端判定转写失败。
- 文件损坏/解码失败 → 400；模型未就绪（下载失败等）→ 503；`/health` 里 `whisper` 字段报告 `not_loaded / ready / error(load_failed)`，但 whisper 挂了不影响 `/health` 返回 ok（OCR 主功能优先）。

### 硬件要求与耗时
- **CPU 即可跑**（默认 `int8` 量化），无 GPU 要求；有 NVIDIA GPU（CUDA 12）时自动用 GPU，可把 `WHISPER_COMPUTE_TYPE` 改成 `float16`。
- 参考耗时（`small` + int8）：普通 4 核 CPU 上转写一段 **60 秒音频约 30–90 秒**；GPU 上约 5–10 秒。想更快可换 `tiny/base`（精度略降）。
- 内存：small int8 加载后约占 1GB 左右（与 PaddleOCR 共存没问题）。

### 环境变量（都有默认值，不设也能跑）
| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `WHISPER_MODEL_SIZE` | `small` | tiny/base/small/medium/large-v3 等 |
| `WHISPER_COMPUTE_TYPE` | `int8` | CPU 推荐 int8；GPU 可用 float16 |
| `WHISPER_MODEL_DIR` | 服务目录下 `.whisper-cache` | 模型下载/缓存目录 |

### 首次启动会下载模型（需外网）
首次调用 `/transcribe` 时才懒加载：从 HuggingFace 下载 CT2 格式模型（`small` 约 **500MB**，`tiny` 约 75MB），存入 `WHISPER_MODEL_DIR`。下载慢/不通可在 start-service.ps1 里打开 `HF_ENDPOINT=https://hf-mirror.com` 注释。

### 离线部署：预下载模型
在有外网的机器上先把模型拉到 `WHISPER_MODEL_DIR`，之后整目录拷走即可离线跑：
```powershell
.venv\Scripts\python.exe -c "from faster_whisper import WhisperModel; WhisperModel('small', compute_type='int8', download_root=r'D:\kaoyan\SoftwareEngGroup4\vision-service\.whisper-cache')"
```
目录里出现 `models--Systran--faster-whisper-small\...` 即成功；服务启动后首次 `/transcribe` 不再联网。

## 后端怎么切

| 场景 | 启动方式 |
| --- | --- |
| 假识别（不依赖本服务） | `SPRING_PROFILES_ACTIVE=dev,mock-ai` |
| 真实识别 | `SPRING_PROFILES_ACTIVE=dev,mock-ai` + `AI_VISION_PROVIDER=local` |

```powershell
$env:SPRING_PROFILES_ACTIVE='dev,mock-ai'
$env:AI_VISION_PROVIDER='local'
cd D:\SoftwareEngGroup4-latest\backend
mvn spring-boot:run -Dmaven.test.skip=true
```
服务地址可用 `AI_LOCAL_VISION_URL` 覆盖，默认 `http://127.0.0.1:8300/recognize`。

## 识别规则
1. OCR 只保留置信度 ≥ 0.5 的文字行，拼成题干。
2. 每个知识点用「名称 + 别名」做命中打分，长词权重更高（避免「栈」压过「栈和队列」）。
3. 科目由命中知识点的 code 前缀决定：`DS`→数据结构、`CO`→计算机组成原理、`OS`→操作系统、`CN`→计算机网络；再叠加科目关键词兜底。
4. 置信度：无命中 0.45（前端会提示核对），命中越集中越高，上限 0.95。
5. 选项按 `A.` / `A、` / `A)` 行提取，图片里选项没标号时返回空数组，不影响流程。

## 知识点有更新怎么办
重新导出词典（表结构变、知识点增删后都要做一次）：
```powershell
docker exec kaoyan-mysql mysql -uroot -proot123456 --default-character-set=utf8mb4 -N -B -D kaoyan_ai -e "SELECT kp.id, kp.code, kp.name, IFNULL(GROUP_CONCAT(a.alias SEPARATOR '|'),'') FROM knowledge_point kp LEFT JOIN knowledge_point_alias a ON a.knowledge_point_id=kp.id WHERE kp.status=1 AND kp.subject='408' GROUP BY kp.id, kp.code, kp.name ORDER BY kp.id;" > kp-raw.tsv
```
再按 README 里的脚本把 `kp-raw.tsv` 转成 `knowledge-points.json`（或直接让模型按同样格式改 JSON），重启服务生效。

## 已知限制
- 手写、严重倾斜、低分辨率截图会掉字，置信度会低，前端会要求手动改题干。
- 纯公式/纯图表的题目（没有中文关键词）容易落到「其他」，属于意料之内。
- 服务没启动时后端报「识别服务不可用，请确认 vision-service 已启动」，任务标记可重试。
