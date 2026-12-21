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

## 扩到双实例（可选）

pc1 当前是**单后端**，`REALTIME_CLUSTER_ENABLED` 保持 `false` 即可，行为与之前完全一致。
要跑两个后端副本时（参考 `deploy/docker-compose.yml` 的 `backend-1` / `backend-2`）：

1. 两个实例连同一个 Redis，`REALTIME_CLUSTER_ENABLED=true`、`REALTIME_CLUSTER_CHANNEL` 两边一致。
2. 打开后服务端主动推送（通知、推荐、学习计划）会经 Redis Pub/Sub 扇出到所有实例的在线连接，
   每个实例只投自己注册表里的连接，自环由帧里的 `origin` 过滤；聊天 token 流不参与广播。
3. 定时任务仍需自行确认幂等：`@SchedulerLock` 目前只覆盖平台侧 5 个任务。

## 资源占用（2026-12-19 实测）

- pc1 原有容器 ≈ 1.15 GiB；迁入组件 ≈ 8.6 GiB（中间件 4.29 + 后端 1.0 + 识图峰值 3.3）。
- WSL 可用内存 13.88 GiB，迁入后余量约 4.1 GiB，**不需要降配**。
- 验收线：迁移后 WSL `available` ≥ 2 GiB，且没有容器 `OOMKilled`。

## 接入真实 SMTP

默认发信走同一 compose 网络里的 mailpit，只用于本地收信测试，真实邮箱收不到验证码。要发真实邮件：

1. 在 pc1 的 `/home/hyj/kaoyan/server/.env` 里改邮件段（键位与注释见 `server/.env.example`）：
   `MAIL_HOST` 换成服务商地址、`MAIL_PORT`、`MAIL_USERNAME`（发件邮箱）、`MAIL_PASSWORD`
   （Brevo / SMTP2GO 填 SMTP key，QQ 邮箱填授权码，都不是登录密码）、`MAIL_SMTP_AUTH=true`、
   `MAIL_STARTTLS=true`、`MAIL_HELO_HOST`（填服务商域名，QQ 用 `qq.com`），`MAIL_FROM` 改成与
   `MAIL_USERNAME` 一致且服务商后台已验证的地址。服务商对照：Brevo `smtp-relay.brevo.com:587`｜
   SMTP2GO `mail.smtp2go.com:2525`｜QQ 邮箱 `smtp.qq.com:587`。
2. 重建后端容器（只改 `.env` 不重建不生效）：

   ```powershell
   ssh pc1 "wsl -d Ubuntu-24.04 -e docker compose -f /home/hyj/kaoyan/server/docker-compose.yml up -d --force-recreate backend"
   ```

3. 验证：注册页发一次验证码，看日志有无发信异常：`server/scripts/logs-server.ps1 -Service kaoyan-backend`。
4. 回滚：`MAIL_HOST` 改回 `mailpit`（其余键留着不影响），再执行第 2 步。

几点说明：

- `MAIL_HOST` 在 `server/docker-compose.yml` 里写成 `${MAIL_HOST:-mailpit}`，所以 `.env` 能覆盖它；
  没设时仍是 mailpit，与改动前的行为一致。
- pc0 上的 `deploy/mail.env` 只对本地/回滚跑法（`tools/start-backend.ps1`）有效。后端镜像的构建上下文是
  `backend/`，`deploy/.env` 与 `deploy/mail.env` 都不会进容器，pc1 上只认 `server/.env`。
- 密钥只写 pc1 的 `server/.env`（已被 `.gitignore` 忽略）。仓库是公开的，任何真实口令都不要进
  `.env.example`、文档或提交记录。
- QQ 邮箱实测**只认 `AUTH LOGIN`，拒绝 `AUTH PLAIN`**（curl 复现 `curl: (67) Login denied`，
  换 `--login-options AUTH=LOGIN` 后拿到 `235 Authentication successful`）。Jakarta Mail 默认会依次尝试
  多种机制，所以在 `server/.env` 里再加一行钉住它：

  ```dotenv
  SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH_MECHANISMS=LOGIN
  ```

  这行走 Spring Boot 松散绑定，等价于 `spring.mail.properties.mail.smtp.auth.mechanisms`，
  不用改 `application.yml`，也不用重建后端镜像。
- 改完可以先不动后端，用 curl 单独验一次凭据（QQ 为例，`-K -` 让口令走 stdin、不进远端 argv）：

  ```powershell
  ssh pc1 "wsl -d Ubuntu-24.04 -e curl -sS -K -" < 本地的 curl 配置文件
  ```

  配置里写 `url = "smtp://smtp.qq.com:587"`、`ssl-reqd`、`user`、`login-options = "AUTH=LOGIN"`、
  `mail-from` / `mail-rcpt`、`upload-file`（指向 pc1 上一个写好的 `.eml`）。看到 `235` 即凭据可用。
- pc1 上的容器需要能出网到服务商端口（587 / 2525）。mailpit 在 pc1 没有发布端口，切真实发信后就闲置了。

## 兜底

主端点（服务器大模型）连不上 / 超时 / 上游异常时，后端自动改调 `LLM_FALLBACK_*` 指向的官方 API。
默认关闭（`LLM_FALLBACK_ENABLED=false`），配好 Key 再打开。已吐出的内容不会切换端点，
中途失败仍按原有逻辑报错并整条重跑。

### 接入

1. 在 pc1 的 `server/.env` 里填 `LLM_FALLBACK_API_KEY`，并把 `LLM_FALLBACK_ENABLED` 改成 `true`。
   `LLM_FALLBACK_BASE_URL` / `LLM_FALLBACK_MODEL` 默认指向 DeepSeek，换其它 OpenAI 兼容服务时一起改，
   其余超时、失败阈值、冷却用默认值即可。
2. **`LLM_FALLBACK_MODEL` 要写真实模型 id，`LLM_FALLBACK_MAX_TOKENS` 要放大到 8192**（2026-12-20 实测）：
   - `deepseek-chat` 已被别名到 `deepseek-flash`（DeepSeek-V4.1-Flash），请求能成但返回的 `model` 是
     `deepseek-flash`；直接写真实 id，别依赖别名。用 `GET /v1/models` 确认该 Key 到底开放哪些模型。
   - V4.1-Flash 的 `effort` 默认 high，会先流式吐 `reasoning_content`，且**思考 token 计入 `max_tokens`**。
     一道 408 RAG 题实测思考 1503~1888 token，`max_tokens=2048` 时 `finish_reason=length`、正文被截断；
     改 8192 后 `finish_reason=stop`、正文完整收尾。`application.yml` 的兜底默认值仍是 2048，必须在 `.env` 里显式覆盖。
   - 思考内容不会漏到界面上：`OpenAiSseParser` 只读 `delta.content`，`reasoning_content` 直接忽略。
   - `chat_template_kwargs.enable_thinking` 对 DeepSeek 无效但也不会报错（实测原样忽略），不用为它改代码。
   - 生成预算放大后，非流式整段生成更久，建议把 `LLM_FALLBACK_READ_TIMEOUT` 从 120 提到 300，与主端点对齐。
3. 重建后端容器（命令同上）。
4. 生效判据：后端启动日志出现 `LLM 兜底已启用：主端点 qwen3-8b 不可用时改调 deepseek-flash`。
   `enabled=true`、Key 非空、Base URL 非空三个条件缺一个就不会启用。

### 切换规则（`FallbackLlmClient`）

- 只在网络错误、超时、上游异常、上游流被提前关闭这四类情况切换；400 / 401 / 403 / 404 / 422 一律不兜底，
  配置写错会直接报错，不会被静默掩盖。
- 流式回答只在「一个字都还没吐出来」时切；已经吐过内容再换端点会让回答重复，这类失败交给上层整条重跑。
- 连续失败 `LLM_FALLBACK_FAILURE_THRESHOLD`（默认 2）次后进入 `LLM_FALLBACK_COOLDOWN_SECONDS`（默认 60）
  秒冷却，冷却期内直接走兜底、不再探测主端点；主端点成功一次即清零。
- 每次切换都会打日志 `LLM 主端点不可用，切换兜底 code=... status=...`。

### 演练

临时把 `server/.env` 的 `LLM_BASE_URL` 指到一个不存在的端口并重建后端，提问一次，日志应出现「切换兜底」
且回答正常返回；改回原值再重建，冷却期满后自动回到主端点。2026-12-20 实测记录：

- 切换日志：`LLM 主端点不可用，切换兜底 code=LLM_NETWORK_ERROR status=0 emitted=0 cooldownUntil=0`，
  回答照常返回、`finish_reason=stop`、引用标注也在。
- 看 SSE 时别被 `event:meta` 骗了：meta 在切换发生之前就发出，里面的 `model` 仍是主端点名（`qwen3-8b`）；
  **`event:done` 的 `model` 才是真正服务的端点**（演练时为 `deepseek-flash`）。
- 连续失败达到阈值后进冷却，冷却期内的请求约 2 秒返回、直接走兜底，不再探测主端点。
- 不止「连不上」会触发：主端点在 `LLM_FALLBACK_FIRST_TOKEN_TIMEOUT`（45 秒）内没吐出首 token 同样会切，
  日志是 `code=TimeoutException`。模型冷启动或网关失联时就是这条路径，用户侧仍能拿到完整回答。

范围限制：只兜 LLM。embedding、Milvus、识图与转写都不做兜底，所以主端点挂掉时问答文字能出，
知识库向量检索仍不可用。
