# 考研 AI 导学系统

## 技术栈

- Java 17
- Spring Boot
- MyBatis-Plus
- MySQL
- Redis
- RabbitMQ
- Elasticsearch 8.15.3 + IK（全文搜索）
- MinIO
- Vue 3
- Docker Compose

## 项目目录

- backend：后端代码
- frontend：前端代码
- deploy：Docker 和 Nginx 配置
- knowledge：数学一知识库源文件与导入脚本
- docs：设计文档
- tools：一键启动、停止与验收脚本

## 一键启动（IntelliJ IDEA）

前置：Docker Desktop 已启动、JDK 17 与 Maven 已配置（IDEA 自带 Maven 即可），前端首次会自动 `npm install`。首次启动 Elasticsearch 镜像需要联网下载 IK 插件。

clone 后直接用 IDEA 打开仓库根目录（Maven 项目会自动导入 backend），然后在右上角运行配置下拉里选中：

```text
一键启动      <-- 选这个，点绿色三角
```

点一次即可同时拉起三个任务：`基础设施: 容器启动`（MySQL / Redis / RabbitMQ / Mailpit / Elasticsearch+IK）→ `前端: 依赖安装` → `前端: 开发服务`（Vite）→ `后端: 应用主类启动`（dev profile，Flyway 自动建表）。Run 面板里会出现三个并行标签页，日志互不干扰，停哪个就点对应标签页的停止按钮。

首次启动如果后端比 MySQL 先就绪而报连接失败，再点一次运行即可（容器此时已经健康）。只想单独启动某一块时，直接选对应的 `基础设施:` / `后端:` / `前端:` 配置，例如 `基础设施: 容器启动`、`后端: 应用主类启动`、`前端: 开发服务`。

搜索索引不需要手工初始化：后端启动后会自动检查 `kaoyan_material_read` / `kaoyan_question_read` 别名，缺失时在后台等待 Elasticsearch 就绪并自动全量重建。若当前机器的 MySQL 里还没有已发布资料，搜索服务本身可用但资料结果为空，可按 [knowledge/math1/README.md](knowledge/math1/README.md) 导入并发布内容。

> 搜索页开发环境下默认走真实接口；如果浏览器曾执行过 `localStorage.setItem('sa_search_mock','on')`，会改走前端 Mock 样例数据。排查“为什么只有我能搜”时，先执行 `localStorage.removeItem('sa_search_mock')` 再刷新。

## 一键启动（Windows）

仓库里唯一的一键启动脚本是 `tools\start-pc0.ps1`（右键「使用 PowerShell 运行」，或在终端执行）：

```powershell
pwsh -ExecutionPolicy Bypass -File tools\start-pc0.ps1
```

脚本幂等，可反复执行，依次完成：

1. 拉起 Docker Desktop（未运行时）并启动中间件容器（MySQL / Redis / RabbitMQ / Kafka / Nginx / Mailpit / MinIO，只 `docker start` 已存在的容器）；
2. 启动后端 `backend\target\kaoyan-backend-1.0.0.jar`（工作目录为仓库根，自动读取 `deploy\.env`；启动前需先 `mvn -DskipTests package` 打好 jar）；
3. 启动识别服务 `vision-service`（8300，调用其 `start-service.ps1`）；
4. 只读检查 pc1 模型网关，最后打印各项状态汇总。

可用参数：`-SkipBackend`（只起中间件和识别服务）、`-SkipVision`（不起识别服务）。

入口：前端 http://localhost:8088（Nginx，需 nginx 容器已载入前端构建镜像），后端 http://localhost:8080，识别服务 http://127.0.0.1:8300/health。后端日志在 `logs\backend-stdout.log`、`logs\backend-stderr.log`，识别服务日志在 `vision-service\service.log`。

## 容器化答辩部署

安装 Docker Desktop 后，可一次构建并启动双后端、Nginx、MySQL、Redis、RabbitMQ、Kafka、
MinIO、Milvus、Elasticsearch 等容器：

```powershell
docker compose -f deploy\docker-compose.yml up -d --build
```

访问 `http://localhost:8088`。Nginx 使用 `least_conn` 在学生/管理 API 与 WebSocket 间分发到
`backend-1`、`backend-2`；识别服务仍在宿主机 8300，容器通过 `host.docker.internal` 调用。
离线镜像交付由小组统一打包，本命令是联网环境下的完整容器化启动入口。

## 手工启动（排查问题时用）

1. 启动 Docker Desktop
2. 执行 `pwsh tools\start-infra.ps1`（首次自动生成 `deploy/.env`，并只启动核心容器）
3. 进入 backend，执行 `mvn spring-boot:run`；Flyway 会自动建表或升级数据库
4. 进入 frontend，执行 `npm install` 和 `npm run dev`

如果直接执行 `docker compose up -d`，会同时拉起 Kafka、Flink、Milvus、Nginx 等全部可选服务，首次启动更慢；日常开发推荐使用上面的脚本或 IDEA 一键启动。

## IDEA 共享配置说明

仓库内置共享运行配置（`.idea/runConfigurations`），显示名全为中文：

| 运行配置 | 作用 |
| --- | --- |
| `一键启动` | 一次拉起基础设施 + 前端 + 后端 |
| `基础设施: 容器启动` | 只启动 MySQL / Redis / RabbitMQ / Mailpit / Elasticsearch+IK |
| `后端: 应用主类启动` | 直接跑 `KaoyanApplication`（dev profile） |
| `后端: Maven 启动` | `mvn spring-boot:run` |
| `前端: 依赖安装` | `npm install` |
| `前端: 开发服务` | `npm run dev`（启动前自动先装依赖） |

脚本说明：`tools/start-pc0.ps1` 是唯一的一键启动脚本；`tools/start-infra.ps1` 启动核心基础设施（被 `tools/start-backend.ps1` 复用）；`tools/stop-all.ps1` 用于停止容器/记录过的开发进程。

共享入库：`misc.xml`、`modules.xml`、`vcs.xml`、`encodings.xml`、`compiler.xml`、`runConfigurations/*.xml`、`frontend.iml`。
个人/机器相关一律忽略：`workspace.xml`、`tasks.xml`、`usage.statistics.xml`、`shelf/`、`jarRepositories.xml`、`dictionaries/`、`dataSources*`、`httpRequests/`，以及 IDEA 导入 Maven 时自动生成的 `backend/*.iml`。

## 访问地址

- 前端：http://localhost:5173
- Swagger：http://localhost:8080/swagger-ui/index.html
- 健康检查：http://localhost:8080/api/v1/health/ready
- Elasticsearch：http://localhost:9200
- RabbitMQ 管理页：http://localhost:15672
- Mailpit 收件箱：http://localhost:8025

## 真实邮箱验证码

默认使用本地 Mailpit，只用于开发调试，不会把邮件投递到真实邮箱。需要向真实邮箱发送验证码时，可使用 Brevo、SMTP2GO 或 QQ 邮箱 SMTP：

```powershell
pwsh tools/start-backend.ps1
```

首次运行会引导选择服务商、填写 SMTP 账号和授权码，并生成不入库的 `deploy/mail.env`。之后 IntelliJ 或命令行启动都会读取该配置。已配置过时，使用 `-Reconfigure` 重新选择服务商。

QQ 邮箱填写的是 SMTP 授权码，不是 QQ 登录密码；Brevo、SMTP2GO 需先在服务商控制台启用 SMTP 并生成凭据。免费额度以服务商当前控制台为准。
