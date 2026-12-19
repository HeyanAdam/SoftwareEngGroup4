# 任务 B：Nginx 部署与性能报告操作手册

> 负责人：1 人  
> 建议分支：`perf/nginx-performance`  
> 目标仓库：`HeyanAdam/SoftwareEngGroup4`  
> 目标分支：`main`  
> 最终交付：性能优化 Word 报告，交给组长汇总

## 1. 任务目标

本任务包含：

1. 完成前端 Nginx 动静分离部署：
   - 前端静态资源由 Nginx 直接提供。
   - `/api` 转发给后端。
   - `/ws` 支持 WebSocket 升级。
   - 刷新 Vue 前端深链接不出现 404。
2. 完成慢页面排查：
   - 采集优化前基线。
   - 找出主要慢点。
   - 实施 Nginx 缓存和压缩。
   - 用相同环境复测并形成数据对比。
3. 整理 Word 性能报告，交给组长。

本任务不负责权限菜单和 AI 模型接入。不要顺带修改任务 A 的页面权限或 API Key。

## 2. 当前状态

远程 `main` 已有：

- 路由懒加载。
- 组件/页面构建分包。
- Vite 构建期 `.gz`、`.br` 压缩文件。
- `deploy/nginx.conf` 中的 `/api`、`/ws` 反向代理。

当前缺口：

- `nginx.conf` 没有静态站点根目录。
- 没有 SPA 的 `try_files ... /index.html`。
- 没有带哈希静态资源的长期缓存策略。
- 没有把 Nginx 服务加入 Docker Compose。
- `deploy/docker-compose.yml` 实际没有 README 中描述的 Nginx 服务。

当前文件：

```text
frontend/vite.config.ts
frontend/package.json
deploy/nginx.conf
deploy/docker-compose.yml
deploy/.env.example
```

## 3. 已知生产构建基线

2026-11-25 对远程 `main` 执行 `npm ci && npm run build` 成功，构建结果：

| 文件 | 原始大小 | gzip 后 |
|---|---:|---:|
| 主 JS 包 `index-*.js` | 874.46 KB | 274.91 KB |
| 全局 CSS `index-*.css` | 362.16 KB | 47.96 KB |
| 后台运营概览路由 JS | 503.68 KB | 169.24 KB |
| AI 聊天路由 JS | 29.21 KB | 10.59 KB |
| 文件页面路由 JS | 30.20 KB | 10.62 KB |

这不是页面加载时间，而是构建产物体积。运行时仍必须用浏览器重新测量。

现有后台大屏接口性能证据表明：

- 冷启动约 393ms。
- 缓存命中后约 6–12ms。
- 因此大屏慢点更可能在前端资源、组件初始化和图表渲染，而不是数据库查询。

## 4. 新建 B 分支的时机

推荐采用低风险的串行分支流程：

1. 现在先从当前 `main` 采集 P0 历史性能基线。
2. 现在可以写报告提纲、准备 Dockerfile 和 Nginx 配置草案，但不要提前创建正式开发分支。
3. 等任务 A 合并后，再从最新 `main` 创建 `perf/nginx-performance`。
4. 在正式分支中实现 Nginx、采集 P1/P2 数据并完成报告。

这样不需要 rebase。如果任务 B 已经开始在独立分支提交代码，再使用本文第 12 节的 rebase 方案。

不要从任务 A 的分支继续开发。

### 4.1 本地命令行方式

任务 A 合并后执行：

```powershell
git status
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c perf/nginx-performance
```

如果工作区已有其他人的未提交修改，先确认归属，不要覆盖或强行清理。

### 4.2 GitHub 网页方式

任务 A 合并后：

1. 打开 `https://github.com/HeyanAdam/SoftwareEngGroup4`。
2. 切换到最新 `main`。
3. 点击分支下拉框。
4. 从 `main` 创建 `perf/nginx-performance`。
5. 在本地或 Codespaces 中切换到该分支。

## 5. 优化前性能基线

必须先测优化前版本，否则最终无法证明 Nginx 带来了改善。

### 5.1 性能测试的三个阶段

开发和合并顺序不是一回事，按以下时间线执行：

| 阶段 | 时间 | 使用代码 | 运行方式 | 用途 |
|---|---|---|---|---|
| P0 历史基线 | 任务 B 开始时，可与任务 A 开发同时进行 | 当前 `main` | `npm run preview` | 了解项目最初的包体积和页面性能 |
| P1 单项基线 | 任务 A 合并，B 从最新 `main` 新建分支后 | A+B 的最终前端代码 | `npm run preview` | 作为 Nginx 优化前基线 |
| P2 优化后 | 同一份 A+B 代码 | A+B 的最终前端代码 | Nginx 容器 | 与 P1 做同版本、同环境对比 |

正式报告中的主对比必须是 **P1 对 P2**：

- 两次运行的前端代码完全相同。
- P1 不使用 Nginx 静态缓存和 Nginx 静态压缩。
- P2 使用 Nginx 动静分离。
- 这样才能单独说明 Nginx 带来的收益。

P0 可以作为“项目历史基线”放在报告附录，但不要把 P0 直接与 P2 比较后宣称全部提升都来自 Nginx，因为中间还合并了任务 A。

任务 A 开发期间仍可同步准备 Dockerfile、Nginx 配置和自动化步骤，但性能报告中的最终数据要等任务 A 合并后重新采集。

### 5.2 准备生产构建

不要使用 `npm run dev` 作为正式性能数据，开发模式包含热更新和非优化代码。

```powershell
cd frontend
npm ci
npm run build
npm run preview
```

访问 Vite Preview 给出的地址。

### 5.3 固定测试条件

所有前后对比必须保持一致：

- 同一台电脑。
- 同一浏览器版本。
- Chrome 无痕窗口。
- DevTools 禁止缓存。
- Mobile 或 Fast 3G/Slow 4G 限速一致。
- 同一个后端和数据库。
- 后端已预热。
- 每次至少测试 5 次，记录中位数。

### 5.4 使用 Chrome DevTools

#### Network

记录：

- 首次加载下载总字节数。
- JS/CSS 数量。
- 最大 JS/CSS 文件。
- 静态资源是否返回 gzip。
- API 请求耗时。
- WebSocket 是否连接成功。

#### Performance

分别录制：

1. 登录页首次加载。
2. 学生登录后的首个页面。
3. `/chat` 页面加载及首次发送消息。
4. 管理员 `/admin/dashboard` 页面加载。

重点查看：

- FCP。
- LCP。
- TBT。
- CLS。
- Long Task。
- 主线程 JavaScript 执行时间。
- ECharts 初始化和重绘时间。

#### Coverage

使用 Coverage 面板检查：

- 首屏下载但没有执行的 JS。
- 首屏下载但未使用的 CSS。
- 主要未使用代码来自哪个依赖。

### 5.5 使用 Lighthouse

在无痕窗口打开生产地址，选择：

- Mobile。
- Performance。
- Simulated throttling。

保存 Lighthouse HTML/JSON 报告和分数截图。

### 5.6 使用构建产物分析

至少记录：

```powershell
cd frontend
npm run build
```

输出中会出现 chunk 大小警告。将主要 chunk 大小复制到报告表格。

如需更细的依赖占比，可在临时分支增加 `rollup-plugin-visualizer`，生成分析图。分析插件如果不需要进入正式依赖，应在提交前确认是否保留。

### 5.7 判断慢点

根据当前代码，优先检查：

1. `frontend/src/main.ts` 是否全量注册 Element Plus。
2. `/admin/dashboard` 是否一次加载三张 ECharts。
3. API 耗时还是前端渲染耗时。
4. 路由切换时是否重复下载大型公共 chunk。
5. Nginx 是否真的返回了压缩和缓存响应头。

## 6. 完成 Nginx 动静分离

### 6.1 Nginx 配置目标

修改 `deploy/nginx.conf`，至少包含：

```nginx
root /usr/share/nginx/html;
index index.html;

location = /index.html {
    add_header Cache-Control "no-cache";
}

location ~* \.(js|css|png|jpg|jpeg|gif|svg|webp|woff2?|ttf|otf|ico)$ {
    try_files $uri =404;
    expires 1y;
    add_header Cache-Control "public, immutable";
    gzip_static on;
}

location / {
    try_files $uri $uri/ /index.html;
}
```

保留并检查现有 `/api/` 和 `/ws/`：

```nginx
location /api/ {
    proxy_pass http://kaoyan_api;
}

location /ws/ {
    proxy_pass http://kaoyan_api;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection $connection_upgrade;
}
```

配置原则：

- 带内容哈希的 JS/CSS 可以长期缓存。
- `index.html` 不能长期缓存，否则发版后用户可能继续加载旧资源。
- `/api/` 和 `/ws/` 不能套用静态文件缓存。
- `/ws/` 必须保留 Upgrade 头。
- Vue 深链接刷新必须回退到 `index.html`。

### 6.2 压缩说明

Vite 已经生成 `.gz` 和 `.br`：

- 标准 Nginx 镜像一般可使用 `gzip_static on`。
- 不一定包含 Brotli 模块，因此不能默认写 `brotli_static on`。
- 若要使用 `.br`，先确认镜像包含 Brotli 模块，并实际检查响应头。

### 6.3 新增前端生产镜像

建议新增 `deploy/frontend.Dockerfile`，采用多阶段构建：

```dockerfile
FROM node:22-alpine AS build
WORKDIR /app
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM nginx:1.27-alpine
COPY deploy/nginx.conf /etc/nginx/nginx.conf
COPY --from=build /app/dist /usr/share/nginx/html
```

实际 Node/Nginx 主版本应与项目 CI 和团队约定一致；如果仓库已经固定版本，以仓库版本为准。

### 6.4 修改 Docker Compose

在 `deploy/docker-compose.yml` 中增加 Nginx 服务，例如：

```yaml
  nginx:
    build:
      context: ..
      dockerfile: deploy/frontend.Dockerfile
    container_name: kaoyan-nginx
    restart: unless-stopped
    ports:
      - "${NGINX_PORT}:80"
    extra_hosts:
      - "host.docker.internal:host-gateway"
```

当前正式部署使用两个无状态后端容器，Nginx 配置为：

```nginx
upstream kaoyan_api {
    least_conn;
    server backend-1:8080 max_fails=3 fail_timeout=15s;
    server backend-2:8080 max_fails=3 fail_timeout=15s;
    keepalive 32;
}
```

MySQL、Redis、RabbitMQ、MinIO 等共享状态留在 Compose 内网；`nginx` 通过
`depends_on` 等待两个后端健康后再启动。宿主机 8080 后端仅保留为本地开发方式，
答辩容器部署不再使用它。

### 6.5 启动与检查

```powershell
cd deploy
docker compose build nginx
docker compose up -d nginx
docker compose ps
```

检查首页：

```powershell
curl.exe -I http://localhost:8088/
```

检查深链接：

```powershell
curl.exe -I http://localhost:8088/study-plans
curl.exe -I http://localhost:8088/chat
```

检查静态资源：

```powershell
curl.exe -I -H "Accept-Encoding: gzip" http://localhost:8088/assets/<实际文件名>.js
```

预期：

- 首页和深链接返回 200。
- 静态资源存在长期缓存响应头。
- gzip 已启用时出现 `Content-Encoding: gzip`。
- `/api` 请求能到后端。
- 前端 WebSocket 聊天能连接。

最后必须打开真实浏览器验证，不能只依赖 `curl`：

1. 登录。
2. 打开学习计划或聊天页面。
3. 刷新深链接。
4. 发送一次聊天。
5. 打开管理员后台。
6. 检查 Network 无 404、无 WebSocket 握手失败。

## 7. 优化后复测

正式复测必须满足：

1. 任务 A 已经合并到 `main`。
2. 任务 B 的正式分支基于任务 A 合并后的最新 `main`；如果 B 曾提前产生提交，则已经完成 rebase。
3. 前后两次测试使用同一份前端构建产物。
4. 唯一主要差异是：P1 由 Vite Preview 提供，P2 由 Nginx 提供。

如果时间不足，至少保留 P0 作为历史参考，但仍应完成 P1 对 P2 的同版本测试。不能只比较开发服务器和 Nginx。

至少生成以下对比表：

| 指标 | 优化前 | 优化后 | 变化 |
|---|---:|---:|---:|
| 首屏传输字节 |  |  |  |
| 主 JS 原始大小 |  |  |  |
| 主 JS gzip 大小 |  |  |  |
| FCP |  |  |  |
| LCP |  |  |  |
| TBT |  |  |  |
| CLS |  |  |  |
| 后台大屏可交互时间 |  |  |  |
| 路由切换时间 |  |  |  |
| 大屏 API 耗时 |  |  |  |

不要只记录“页面变快了”。必须说明：

- 哪个页面。
- 哪项指标。
- 测量工具。
- 网络条件。
- 数据是取一次还是多次中位数。
- 优化来自缓存、压缩、请求减少还是代码拆分。

## 8. 证据文件整理

建议在以下目录保存原始证据：

```text
docs/00_项目管理/evidence/page-performance/
```

建议文件命名：

```text
01-before-lighthouse.html
02-after-lighthouse.html
03-before-network.png
04-after-network.png
05-before-performance.png
06-after-performance.png
07-build-before.txt
08-build-after.txt
09-nginx-headers-before.txt
10-nginx-headers-after.txt
11-summary.md
```

证据中不能包含：

- Cookie。
- Authorization Token。
- API Key。
- 真实用户邮箱或聊天隐私。
- 数据库密码。

## 9. Word 性能报告要求

最终 Word 由组长汇总或确认文件名。建议报告结构：

1. 封面：
   - 项目名称。
   - 报告名称。
   - 组号、成员、日期。
2. 测试目标。
3. 测试环境：
   - CPU、内存、操作系统。
   - 浏览器版本。
   - 后端和数据库环境。
   - 网络限速。
4. 初始构建结果：
   - 主包、后台大屏包、CSS 大小。
5. 性能问题定位：
   - 浏览器 Network/Performance/Coverage 结果。
   - API 与前端渲染耗时区分。
6. Nginx 动静分离方案：
   - 配置图或流程图。
   - 缓存和压缩策略。
7. 优化前后对比：
   - 数据表。
   - 截图。
8. 主要瓶颈分析：
   - 例如 Element Plus 全量注册、ECharts 路由包过大。
9. 后续建议：
   - 按需导入 Element Plus。
   - 继续拆分重型组件。
   - 接口缓存与页面缓存分离。
10. 结论。
11. 附录：
    - 原始证据文件清单。

Word 报告不需要写满所有浏览器细节，但必须让人能复核测量环境、工具、数据和优化前后差异。

## 10. 验证命令

前端构建：

```powershell
cd frontend
npm ci
npm test
npm run build
```

Compose 配置：

```powershell
cd deploy
docker compose config
docker compose ps
```

如果 CI 有前端、后端、Compose 检查，PR 必须全部通过。

检查 Git：

```powershell
git status
git diff
```

提交前确认没有：

- `deploy/.env`
- 真实 API Key
- `frontend/dist`
- `node_modules`
- 临时截图之外的无关大文件

## 11. 提交和创建 PR

只暂存本任务文件：

```powershell
git add deploy/nginx.conf
git add deploy/docker-compose.yml
git add deploy/frontend.Dockerfile
git add docs/00_项目管理/evidence/page-performance
git commit -m "chore(deploy): serve frontend through nginx"
git push -u origin perf/nginx-performance
```

性能报告类文档可以单独提交：

```powershell
git add docs/00_项目管理/<性能报告或汇总文件>
git commit -m "docs(performance): add before and after benchmark"
git push
```

在 GitHub 创建 PR：

- `base`：`main`
- `compare`：`perf/nginx-performance`
- 标题：

```text
perf: 完成 Nginx 动静分离与页面性能报告
```

PR 描述模板：

```markdown
## 变更
- 增加前端生产镜像
- Nginx 直接托管静态资源
- 保留 /api 和 /ws 反向代理
- 增加静态资源缓存和 gzip_static
- 增加优化前后性能对比证据

## 验证
- [ ] 首页与 Vue 深链接刷新返回 200
- [ ] JS/CSS 返回正确的缓存头
- [ ] gzip 已实际生效
- [ ] /api 请求正常
- [ ] /ws 聊天正常
- [ ] 优化前后测试条件一致
- [ ] PR 中没有密钥和隐私数据
```

## 12. 审核与合并顺序

推荐使用串行、无需 rebase 的流程：

1. 先完成并合并任务 A。
2. 任务 B 执行：

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c perf/nginx-performance
```

3. 在 B 分支完成 Nginx 部署。
4. 完成 P1 对 P2 的同版本性能测试。
5. 更新 Word 报告和证据。
6. 提交 PR，审核通过后合并任务 B。

如果任务 B 已经提前建立了分支并产生提交，也可以在任务 A 合并后执行：

```powershell
git fetch origin
git switch perf/nginx-performance
git rebase origin/main
```

rebase 不一定冲突，只在 A 和 B 修改同一文件的同一区域时才会冲突。当前两个任务的主要文件基本不重叠，但文档、环境示例或部署配置仍可能出现小范围冲突。冲突后必须人工解决并重新测试。

如果 B 分支已经推送到 GitHub 并执行过 rebase，再次推送时使用：

```powershell
git push --force-with-lease origin perf/nginx-performance
```

不要使用普通的 `--force`。如果 B 分支有其他人共同开发，应改用合并 `origin/main` 的方式，避免改写别人依赖的提交历史。

无论采用哪种方式，B 都必须在 A 合并后的最新代码上重新完成 P1/P2 测试。

## 13. 审核人检查清单

- [ ] Nginx 配置确实托管 `frontend/dist`。
- [ ] Vue 深链接刷新不返回 404。
- [ ] `/api` 和 `/ws` 没有套用静态缓存。
- [ ] WebSocket 仍能握手。
- [ ] 静态资源长期缓存，`index.html` 不长期缓存。
- [ ] gzip 通过真实响应头确认。
- [ ] Compose 中没有密钥。
- [ ] 性能测试使用生产构建，不是开发服务器。
- [ ] 优化前后环境一致。
- [ ] 报告中有原始数据，不只是主观结论。
- [ ] Word 报告交给组长，证据文件可追溯。

## 14. 完成定义

以下条件全部满足才算完成：

- Nginx 服务能从 Compose 启动。
- 前端静态资源和后端 API 已分离。
- Vue 深链接刷新正常。
- WebSocket 聊天正常。
- 静态压缩和缓存经过实际验证。
- 优化前后数据完整。
- Word 性能报告已交给组长。
- PR 基于任务 A 合并后的最新 `main`，完成复测、审核并合并到 `main`。
