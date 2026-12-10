# 408 题目本地识别服务（vision-service）

不训练任何模型：**PaddleOCR 提字 + 知识点词典匹配出科目/知识点**。所有依赖、模型缓存都在 D 盘。

## 目录
```
D:\SoftwareEngGroup4-latest\vision-service\
├─ .venv\                    # Python 3.11 虚拟环境（依赖都在这）
├─ .paddle-cache\            # PaddleOCR 模型缓存（约 100MB，别删）
├─ knowledge-points.json     # 导出的 408 知识点 + 别名（与 MySQL 同步）
├─ app.py                    # FastAPI 服务
├─ start-service.ps1         # 启动脚本
└─ service.log / service.err.log
```

## 启动
```powershell
pwsh -File D:\SoftwareEngGroup4-latest\vision-service\start-service.ps1
```
启动后访问 http://127.0.0.1:8300/health 应返回 `{"status":"ok","knowledgePoints":"24"}`。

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
  "confidence": 0.76
}
```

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