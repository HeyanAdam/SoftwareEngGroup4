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

> 搜索页开发环境下直接走真实接口（原 `sa_search_mock` 前端 Mock 已移除）。

## 一键启动（Windows）

双击仓库根目录的 `一键启动.bat` 即可。它只是启动器，逻辑在 `tools\start-entry.ps1`，也可以直接执行：

```powershell
pwsh -File tools\start-entry.ps1                # 启动并打开浏览器
pwsh -File tools\start-entry.ps1 -Recreate      # 改了代理配置后重建容器
pwsh -File tools\start-entry.ps1 -NoBrowser     # 只启动，不开浏览器
```

`一键启动.bat` 同样接受 `--recreate` 与 `--no-browser`。脚本幂等，可反复执行，依次完成：

1. 检查 Docker 守护进程，未运行时拉起 Docker Desktop 并等待就绪（最多 180 秒）；
2. 启动入口 nginx 代理（调用 `deploy\start-proxy.ps1`，先校验 `deploy\certs` 里的自签证书）；
3. 只读体检：HTTPS 入口、明文回滚通道、pc1 模型网关，最后打印状态汇总；
4. 打开浏览器访问正式入口。

入口：正式入口 https://100.97.249.103:8443（自签证书，浏览器首次提示不安全时选继续访问），明文回滚通道 http://localhost:8180（只绑 127.0.0.1）。后端与全部中间件都在服务器（pc1）上，体检用 `server\scripts\health-server.ps1`、看日志用 `server\scripts\logs-server.ps1`；本脚本对 pc1 只读，不做任何变更。

HTTPS 自检依赖 PowerShell 7 的 `-SkipCertificateCheck`；只有 Windows PowerShell 5.1 时会跳过该项，改由明文通道和浏览器验证。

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

脚本说明：根目录 `一键启动.bat` 是双击入口，逻辑在 `tools/start-entry.ps1`（只起 pc0 的入口代理并做只读体检）；`deploy/start-proxy.ps1` 单独起代理 nginx；`server/scripts/*.ps1` 通过 ssh 运维 pc1；上面 IDEA 运行配置走的是本地开发路径，对应 `tools/start-infra.ps1`（启动核心基础设施，被 `tools/start-backend.ps1` 复用）与 `tools/stop-all.ps1`（停止容器/记录过的开发进程）。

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
