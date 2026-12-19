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

# 或者启动 compose 里的全部服务
docker compose -f deploy\docker-compose.yml up -d
docker compose -f deploy\docker-compose.yml ps
```

| 服务 | 地址 |
| --- | --- |
| Nginx | `http://localhost:8088` |
| MySQL | `localhost:3306`（库 `kaoyan_ai`，用户/密码见 .env） |
| Redis | `localhost:6379` |
| RabbitMQ | `localhost:5672`，管理页 `http://localhost:15672` |
| MinIO | API `http://localhost:9000`，控制台 `http://localhost:9001` |
| Milvus | `localhost:19530`，健康检查 `http://localhost:9091/healthz` |
| Mailpit | SMTP `localhost:1025`，页面 `http://localhost:8025` |
| Elasticsearch | `http://localhost:9200`（8.15.3 + IK，首次启动需构建镜像） |
| Kafka | `localhost:9092`，Topic `kaoyan.learning-events.v1` / `kaoyan.profile-updated.v1` |
| Flink Web UI | `http://localhost:8081` |

## Nginx 负载均衡

Nginx 的 `/api/` 使用 `least_conn` 在三台后端实例之间分发请求，`/ws/` 使用
`ip_hash` 保持 WebSocket 长连接命中同一实例。默认节点为
`8080`、`18080`、`18081`：

```powershell
# 构建一次 JAR，启动缺少的节点；已有且健康的 8080 会被自动复用
pwsh tools\start-backend-cluster.ps1

# 重建并启动 Nginx
docker compose -f deploy\docker-compose.yml up -d --build nginx
```

节点 PID 和状态保存在 `logs\backend-cluster\cluster-nodes.json`，各节点日志分别写入
`logs\backend-cluster\backend-<port>.*.log`。Nginx 访问日志会记录
`upstream=`、`upstream_status=` 和 `upstream_time=`，可以直接确认请求实际命中的节点。

如果只需要单后端本地开发，仍可使用 `tools\start-backend.ps1`；需要验证负载均衡时，
请改用上面的集群启动脚本。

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

## MinIO 说明（默认不启用）

`docker-compose.yml` 里的 `minio` 段是**注释状态**，`docker compose up -d` 不会起它。

**为什么注释**：本机 Docker 的出网请求走了 `docker.internal:3128` 代理，访问 Docker Hub 和国内镜像站（`docker.m.daocloud.io`、`docker.1ms.run`、`hub.rat.dev`）统一返回
`Error response from daemon: error from registry: denied`，镜像拉不下来。这是**网络/代理环境问题**，不是 compose 写错。

**未启用时的影响**：后端启动会打印 `MinIO 初始化失败，文件功能暂不可用` 并自动降级，`/api/file/**` 相关接口不可用；
其余模块（认证、RBAC、审计、知识库元数据、问答）不受影响，服务能正常启动。

**怎么启用**（任选其一）：

1. 修好 Docker 出网（Docker Desktop → Settings → Resources → Proxies，关掉/清空代理，或指向本机可用代理端口如 `http://host.docker.internal:7890`），然后：
   ```powershell
   docker pull minio/minio:latest
   ```
2. 或者从任意渠道拿到 `minio/minio` 镜像文件后 `docker load -i minio.tar`，确认
   `docker images | findstr minio` 能看到该镜像，再执行下面第 3 步。
3. 镜像到位后，取消 `docker-compose.yml` 中 `minio:` 整段注释，执行：
   ```powershell
   docker compose up -d minio
   ```
   后端重启时会自动创建 bucket（`kaoyan-files`，见 `MinioStorageService.ensureBucket`），无需手工建桶。

## Milvus 说明

`docker-compose.yml` 已包含 `milvus-etcd` + `milvus-minio` + `milvus-standalone`。
日常开发的一键启动脚本为了减少内存占用不会自动启动这组服务，需要时可单独执行
`docker compose up -d milvus-etcd milvus-minio milvus-standalone`。
未启动时后端会打印 `Milvus 初始化失败，向量检索暂不可用`，问答接口仍能返回，但**不带知识库检索结果**。

另外 `LLM_API_KEY` / `EMBEDDING_API_KEY` 目前是占位符（`sk-替换成你的Key`），
即使把 Milvus 起来，embedding 调用也会 401 —— **先配好真实 Key 再考虑启用 Milvus**，
并且集合 `doc_chunk` 的维度必须与 `EMBEDDING_DIMENSION`（默认 1024）一致，换模型后要删集合重建。
