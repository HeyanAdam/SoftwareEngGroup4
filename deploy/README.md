# deploy/ 基础设施

仓库里**唯一**的环境配置文件就是这里的 `.env`。使用一键启动脚本时，如果文件不存在会自动从 `.env.example` 复制一份且不会覆盖已有配置；手工配置方式是：

```powershell
cd deploy
Copy-Item .env.example .env
```

只需要按需填两个 Key（`LLM_API_KEY`、`EMBEDDING_API_KEY`），其余默认值可直接跑；只使用资料搜索和基础功能时可以留空。
后端启动会自动读这份文件，不需要再复制第二份。

## 启动

```powershell
# 在仓库根目录执行。日常开发推荐：只启动核心服务
# MySQL / Redis / RabbitMQ / Mailpit / Elasticsearch+IK
pwsh tools\start-infra.ps1
docker compose -f deploy\docker-compose.yml ps

# 容器化全栈（两个后端 + Nginx + 数据/中间件）
docker compose -f deploy\docker-compose.yml up -d --build
docker compose -f deploy\docker-compose.yml ps
```

| 服务 | 地址 |
| --- | --- |
| Nginx | `http://localhost:8088` |
| MySQL | `127.0.0.1:13306`（库 `kaoyan_ai`，用户/密码见 .env） |
| Redis | `localhost:6379` |
| RabbitMQ | `localhost:5672`，管理页 `http://localhost:15672` |
| MinIO | API `http://localhost:9000`，控制台 `http://localhost:9001` |
| Milvus | `localhost:19530`，健康检查 `http://localhost:9091/healthz` |
| Mailpit | SMTP `localhost:1025`，页面 `http://localhost:8025` |
| Elasticsearch | `http://localhost:9200`（8.15.3 + IK，首次启动需构建镜像） |
| Kafka | `localhost:9092`，Topic `kaoyan.learning-events.v1` / `kaoyan.profile-updated.v1` |
| Flink Web UI | `http://localhost:8081` |

## 说明

- Kafka 使用 KRaft，容器间监听 `kafka:29092`，宿主机/后端监听
  `localhost:9092`。Flink Checkpoint 与 Savepoint 分别保存在 `flink_checkpoints`、
  `flink_savepoints` Docker Volume。
- 实时推荐作业源码在 `stream-jobs/realtime-recommendation`，Spring Boot 不引入
  Flink 运行时。首次启动后构建并提交：

  ```powershell
  Set-Location stream-jobs/realtime-recommendation
  mvn clean package
  docker cp target/realtime-recommendation.jar kaoyan-flink-jobmanager:/tmp/
  docker exec kaoyan-flink-jobmanager flink run -d /tmp/realtime-recommendation.jar
  ```

  也可以直接执行仓库封装脚本，它会构建 JAR、提交作业并确认进入 `RUNNING`：

  ```powershell
  .\deploy\start-realtime.ps1
  ```

  Flink 容器内默认连接 `kafka:29092`、`redis:6379`、`mysql:3306`；
  从宿主机直接运行作业时可通过环境变量覆盖为 `localhost`。
- 推荐开关默认开启：旧 `ChatAnswerCompletedListener` 只写学习事实，画像更新后
  才由 Kafka 消费者生成新推荐。设置 `REALTIME_RECOMMENDATION_ENABLED=false`
  可回退旧推荐链路。

- `etcd` 是 Milvus 的元数据存储，不对外暴露端口，只在 compose 内网用。
- Milvus 的向量数据落在 `minio` 的 bucket 里，卷是 `milvus_data`。
- MySQL 容器不再直接执行建表脚本。后端启动时由 Flyway 执行
  `backend/src/main/resources/db/migration`，空库和已有非空库使用同一套版本记录。
- 全文搜索索引不需要首次手工初始化：后端启动后在后台等待 Elasticsearch 就绪，发现
  `kaoyan_material_read` / `kaoyan_question_read` 别名缺失会自动重建。需要强制重建时仍可调用：

  ```powershell
  curl.exe -X POST "http://localhost:8080/api/v1/admin/search/reindex" `
    -H "Authorization: <管理员 token>" `
    -H "Content-Type: application/json" `
    -d '{"target":"ALL"}'
  ```

  可通过 `SEARCH_AUTO_INIT=false` 关闭启动自动初始化。若数据库里还没有已发布且带切片的资料，
  搜索服务可用但资料结果为空，需要先导入并发布知识库内容。
- `docker-compose.yml` 中的端口与本地开发账号都提供了与 `application.yml` 一致的默认值，
  新同学不复制 `.env` 也能先启动核心功能；需要真实模型或自定义端口时再创建 `.env`。
- `.env` 已被 `.gitignore` 忽略，**不要提交**。

## MinIO 说明

`docker-compose.yml` 已启用业务 MinIO。容器内后端使用 `http://minio:9000`，
浏览器下载继续通过 Nginx 的 `/kaoyan-files/` 代理，不需要访问宿主机端口。
后端启动时会自动创建 bucket（`kaoyan-files`），无需手工建桶。
MinIO 控制台和管理端口只绑定 `127.0.0.1`，默认不暴露给局域网。

## 应用容器与负载均衡

- `backend-1`、`backend-2` 使用同一份 [backend.Dockerfile](backend.Dockerfile) 镜像构建，均不直接暴露宿主机端口。
- Nginx 的 `kaoyan_api` upstream 使用 `least_conn` 在 `/api/` 上分发；`/ws/` 走单独的
  `kaoyan_ws` upstream，用 `ip_hash` 保证同一浏览器的长连接不跨实例漂移。
- 两个上游都是 `max_fails=3 fail_timeout=15s`：连续失败 3 次后在 15 秒内摘除，
  恢复后自动重新加入；`/api/` 另外配置 `proxy_next_upstream` 做失败转移。
- 访问日志使用 `upstream` 格式，带 `upstream=`、`upstream_status=`、`upstream_time=`，
  `docker logs --tail 50 kaoyan-nginx` 即可确认请求实际落到哪个实例。
- `compose-check` 工作流会先渲染 Compose 配置，再对 `nginx.conf` 执行 `nginx -t`
  （校验时用 `--add-host` 解析 `backend-1`、`backend-2`、`minio` 三个服务名）。
- 登录会话在 Redis，业务数据在 MySQL，文件在 MinIO，因此两个后端实例可共享状态。
- 需要访问识别/转写服务时，容器通过 `host.docker.internal:8300` 访问宿主机上的 `vision-service`。
- 离线镜像文件由小组交付物单独打包；本仓库只负责 Dockerfile、Compose 和 Nginx 配置。
- RabbitMQ 默认预取 20 条，批处理队列可在 1..4 个消费者间扩容；聊天回答使用独立
  `concurrency=1/maxConcurrency=1` 工厂，避免单实例自动扩消费者。Rabbit 以 messageId
  幂等去重，业务键强顺序由 Kafka 的 userId 分区负责。
- 多实例平台的 5 个定时任务由 ShedLock 表互斥；其他业务模块如需锁，在各自任务上追加
  `@SchedulerLock` 即可复用当前公共配置。

## Milvus 说明

`docker-compose.yml` 已包含 `milvus-etcd` + `milvus-minio` + `milvus-standalone`。
日常开发的一键启动脚本为了减少内存占用不会自动启动这组服务，需要时可单独执行
`docker compose up -d milvus-etcd milvus-minio milvus-standalone`。
未启动时后端会打印 `Milvus 初始化失败，向量检索暂不可用`，问答接口仍能返回，但**不带知识库检索结果**。

另外 `LLM_API_KEY` / `EMBEDDING_API_KEY` 目前是占位符（`sk-替换成你的Key`），
即使把 Milvus 起来，embedding 调用也会 401 —— **先配好真实 Key 再考虑启用 Milvus**，
并且集合 `doc_chunk` 的维度必须与 `EMBEDDING_DIMENSION`（默认 1024）一致，换模型后要删集合重建。
