# 服务器侧（pc1）部署

服务器上跑后端、全部中间件、识图与模型；代理服务器（pc0）只保留入口 nginx。

## 组成

| 组件 | 位置 | 说明 |
| --- | --- | --- |
| backend / mysql / redis / rabbitmq / mailpit / minio | `server/docker-compose.yml` | 默认启动 |
| elasticsearch / kafka / flink-* | 同上 | 默认启动，参数沿用 pc0 现状 |
| vision（PaddleOCR + faster-whisper） | 同上 | CPU + 系统内存，不占显存 |
| llm-gateway / llm-text / Ollama / Milvus | pc1 原有的手工容器与 systemd | **配置不动**，只按需下线 `qwen2.5-vl-3b` |

模型网关源码入库在 `server/gateway/app.py`（与 pc1 上 `/opt/gateway/app.py` 对应），
systemd 单元在 `server/gateway/llm-gateway.service`。

## 首次部署

1. 把仓库放到 pc1 的 WSL 里（`/home/hyj/kaoyan`；`/opt` 归 root，hyj 没有免密 sudo）。
2. `cp server/.env.example server/.env`，按实际口令与地址改好（`.env` 不入库）。
3. 模型缓存目录：`mkdir -p /home/hyj/kaoyan/models`，把 pc0 的 PaddleOCR 模型
   （`%USERPROFILE%\.paddlex` 整个目录 → `models/paddlex`）与 whisper 模型
   （`vision-service\.whisper-cache` → `models/whisper`）放进去，
   避免容器首次请求重新下载。目录结构见 `server/.env.example` 的 `MODEL_DIR`。
4. 确认 8080 / 10000 未被占用：`ss -ltnp | grep -E '8080|10000'`。
5. 起服务：`server/scripts/start-server.ps1 -Build`（在 pc0 上执行，内部走 `ssh pc1`）。
6. 迁数据（MySQL dump 必须带 `flyway_schema_history`；MinIO 镜像；向量库重新入库向量化）。
   pc1 的 MySQL 不对宿主暴露端口，导入导出都走 `docker exec kaoyan-mysql`。
7. 重建 ES 索引：`server/scripts/reindex-es.ps1 -Token <管理员 token>`，顺序固定 search → schools。
8. 提交 Flink 作业：`server/scripts/submit-flink-job.ps1`（幂等，已在跑会跳过）。

## 日常

| 操作 | 脚本 |
| --- | --- |
| 启动 / 停止 | `server/scripts/start-server.ps1` / `stop-server.ps1` |
| 看日志 | `server/scripts/logs-server.ps1 -Service kaoyan-backend` |
| 体检（内存余量、容器、网关） | `server/scripts/health-server.ps1` |
| 代理入口 | `deploy/start-proxy.ps1`（pc0） |

## 资源占用（2026-12-19 实测）

- pc1 原有容器 ≈ 1.15 GiB；迁入组件 ≈ 8.6 GiB（中间件 4.29 + 后端 1.0 + 识图峰值 3.3）。
- WSL 可用内存 13.88 GiB，迁入后余量约 4.1 GiB，**不需要降配**。
- 验收线：迁移后 WSL `available` ≥ 2 GiB，且没有容器 `OOMKilled`。

## 兜底

主端点（服务器大模型）连不上 / 超时 / 上游异常时，后端自动改调 `LLM_FALLBACK_*` 指向的官方 API。
默认关闭（`LLM_FALLBACK_ENABLED=false`），配好 Key 再打开。已吐出的内容不会切换端点，
中途失败仍按原有逻辑报错并整条重跑。
