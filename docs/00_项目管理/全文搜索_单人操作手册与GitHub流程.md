# 全文搜索：操作手册与 GitHub 协作流程

> **历史记录（2026-12-19）**：本文是全文搜索阶段的设计/操作记录，正文保留历史内容；**当前实现以代码与 [`三任务当前实现索引`](./三任务当前实现索引.md) 为准**。已过时项：前端 `search.mock.ts` 已删除，始终调用真实接口；联想去掉 `RECENT_SEARCH` / `HOT_SEARCH`，只保留 `KNOWLEDGE_POINT` / `DOCUMENT` / `CORRECTION`；`SearchProperties.hotSearchDays` 配置已移除，首页热词为前端静态常量 `HOT_SEARCH_KEYWORDS`；最近搜索仅存本地 `sa_search_recent`；结果抽屉只展示摘要，“开始练习”仅打开抽屉；“问 AI”跳转带的 `q` 当前尚未被 `ChatPage` 消费；旧 `/search` 重定向到 `/learn/docs` 对应路由并保留 query。

> 适用范围：AI 考研导学系统学生端“资料搜索”  
> 当前演示内容：考研数学一，后续可无缝增加 408 等其他科目  
> 执行模式：1 名成员全栈负责  
> 分支：`feat/fulltext-search` -> `main`  
> 远端仓库：`https://github.com/HeyanAdam/SoftwareEngGroup4`

## 1. 目标与当前现状

本功能不是替代 AI 答疑，而是提供类似百度的“输入关键词后直接看到搜索结果”的学生端资料搜索。

当前项目已经具备的内容基础：

- 数一知识库：43 个知识点节点，其中 25 个叶子知识点。
- 10 份已发布资料：7 张知识卡、3 份专题讲义。
- 74 个已发布文档切片。
- 60 道已审核、已发布题目。
- AI 答疑使用 Milvus 向量检索，负责语义召回和 RAG 回答。

当前缺少的内容：

- 学生端 `/search` 页面。
- Elasticsearch 倒排索引。
- 中文 IK 分词。
- 搜索联想、服务端筛选和相关度排序。
- 服务端高亮结果。
- 基于 `search_after` 的深分页。
- 文档发布后的搜索索引同步。

搜索与 RAG 的职责必须分开：

| 能力 | 技术 | 使用场景 |
|---|---|---|
| 全文搜索 | Elasticsearch | 用户主动输入关键词，查资料、知识点和题目 |
| RAG 语义检索 | Milvus | AI 答疑时召回语义相关资料 |

二者共用同一批已发布内容，但不能互相冒充。

## 2. 最终页面形态

侧边栏只增加“资料搜索”导航入口。搜索结果不放进侧边栏。

### 2.1 未搜索状态

进入 `/search` 时显示搜索首页：

```text
┌────────────────────────────────────────────────────┐
│                    资料搜索                        │
│        搜索已发布的讲义、知识卡和练习题            │
│                                                    │
│ [ 搜索知识点、资料或题目，例如：拉格朗日定理  🔍 ]│
│                                                    │
│ 最近搜索：极限计算  二重积分  全概率公式           │
│ 热门搜索：拉格朗日中值定理  线性方程组  二次型      │
└────────────────────────────────────────────────────┘
```

### 2.2 搜索完成状态

用户按回车或点击搜索后，搜索框移动到顶部，下方直接显示结果：

```text
┌────────────────────────────────────────────────────┐
│ [ 拉格朗日中值定理                           🔍 ] │
├────────────────────────────────────────────────────┤
│ 全部资料 | 讲义 | 知识卡 | 练习题   找到 8 条结果 │
│ 科目：全部 / 数学一 / 408   排序：相关度 / 最新   │
├────────────────────────────────────────────────────┤
│ [讲义] 拉格朗日中值定理及应用                      │
│ ……函数在闭区间连续、开区间可导时，存在……          │
│ 数学一 · 导数与微分 · 第 12 页   [查看资料] [问AI]│
├────────────────────────────────────────────────────┤
│ [练习题] 下列函数满足定理条件的是……                │
│ 难度：中等 · [开始练习]                            │
└────────────────────────────────────────────────────┘
```

页面由同一个路由承载两种状态：

```text
/search
→ 显示居中搜索框、最近搜索和热门搜索

/search?q=拉格朗日中值定理&subject=MATH1&type=ALL
→ 显示顶部搜索框、筛选栏和搜索结果
```

暂不增加顶部全站快捷搜索框。后续如有需要，可复用同一个 `SearchBox.vue`，但搜索结果仍应进入 `/search` 页面。

## 3. 页面交互要求

### 3.1 搜索输入

- 输入两个字后开始请求联想，使用 300 ms 防抖。
- 联想阶段只返回少量标题、知识点和最近搜索，不加载完整结果。
- 按回车或点击搜索按钮后跳转到带 `q` 参数的结果状态。
- 空关键词不允许发起完整搜索。
- 关键词前后空格必须去除。
- 关键词最多允许 100 个字符。

### 3.2 联想

联想来源按优先级组合：

1. 当前用户最近搜索，最多 5 条。
2. 知识点名称和别名。
3. 资料标题。
4. 热门搜索。

联想接口不能返回草稿、撤回文档或未发布题目。

### 3.3 筛选与排序

学生结果页至少支持：

- 类型：全部、讲义、知识卡、练习题。
- 科目：全部；当前只有已导入科目时显示数学一，408 导入后自动出现。
- 知识点：按当前科目加载。
- 排序：相关度、最新更新、题目难度。

筛选和排序全部在 Elasticsearch 侧完成。前端不得先下载全部结果再进行本地筛选。

筛选条件写入 URL，刷新和浏览器前进后退后可恢复。

### 3.4 高亮

- 标题和摘要由 Elasticsearch 返回高亮片段。
- 资料摘要最多返回两段，每段约 90 至 120 字。
- 搜索结果最多高亮前 20 个命中词，避免整段变色。
- 高亮标签使用 `<em>`，前端使用项目已有的 `DOMPurify` 清洗后再渲染。
- 题目结果只索引题干和元数据，不把答案、解析放入学生搜索摘要。

### 3.5 结果操作

资料类结果：

- “查看资料”：打开命中详情抽屉，显示标题、命中段落、科目、知识点和页码。
- “问 AI”：携带当前关键词和命中片段进入 `/chat`。

题目类结果：

- 显示题干预览、难度和知识点。
- “开始练习”进入现有答题链路。
- 不在搜索结果中直接暴露答案。

### 3.6 页面状态

页面必须完整实现以下状态：

| 状态 | 页面表现 |
|---|---|
| 初始状态 | 居中搜索框、最近搜索、热门搜索 |
| 联想加载 | 输入框下方小型加载提示 |
| 搜索结果加载 | 结果卡片骨架屏 |
| 有结果 | 搜索框、筛选栏、结果列表 |
| 无结果 | 说明未命中、提供清空筛选和问 AI |
| 请求失败 | 错误说明和“重新搜索” |
| 无权限 | 使用全站统一无权限提示 |
| 科目暂无内容 | 明确说明当前知识库只收录了哪些科目 |

## 4. Elasticsearch 索引设计

### 4.1 版本与分词

- 使用同一主版本的 Elasticsearch 8.x，团队固定到具体补丁版本。
- 安装与 Elasticsearch 版本完全一致的 IK 插件。
- 索引正文使用 `ik_max_word`。
- 搜索查询使用 `ik_smart`。
- 版本不一致、插件版本不一致都不允许合并。

### 4.2 索引拆分

建议使用两个版本化索引和读别名：

```text
kaoyan_material_v1
kaoyan_question_v1

kaoyan_material_read  -> kaoyan_material_v1
kaoyan_question_read  -> kaoyan_question_v1
```

读别名用于后续重建索引时平滑切换。

### 4.3 资料索引字段

```text
id                  切片唯一 ID
kbId                知识库 ID
docId               文档 ID
chunkId             切片 ID
title               文档标题
content             切片正文
subjectCode         MATH1 / CS408
subjectName         数学一 / 计算机408
docType             LECTURE / KNOWLEDGE_CARD
knowledgePointIds   知识点 ID 数组
knowledgePointNames 知识点名称数组
pageNo              页码，没有真实页码时为 -1
chapter             章节
publishStatus       PUBLISHED
updatedAt           更新时间
```

### 4.4 题目索引字段

```text
questionId          题目 ID
questionCode        题号
stem                题干
subjectCode         科目编码
subjectName         科目名称
type                题型
difficulty          EASY / MEDIUM / HARD
knowledgePointIds   知识点 ID 数组
knowledgePointNames 知识点名称数组
reviewStatus        APPROVED
publishStatus       PUBLISHED
updatedAt           更新时间
```

### 4.5 查询与排序

查询采用：

- 硬过滤：`reviewStatus=APPROVED`、`publishStatus=PUBLISHED`、科目、类型、知识点。
- 多字段匹配：`title^3`、`knowledgePointNames^2`、`content`。
- 完整标题短语额外加权。
- 评分采用 Elasticsearch 默认 BM25。
- 评分类字段 `_score` 必须与确定性字段组成联合排序：

```text
[ _score desc, updatedAt desc, id asc ]
```

深分页使用 `search_after`，不使用越来越大的 `from + size`。

## 5. 后端接口契约

### 5.1 搜索联想

```http
GET /api/v1/search/suggestions?q=拉格朗日&subjectCode=MATH1
```

响应示例：

```json
{
  "items": [
    {
      "text": "拉格朗日中值定理",
      "kind": "KNOWLEDGE_POINT"
    },
    {
      "text": "拉格朗日中值定理及应用",
      "kind": "DOCUMENT"
    }
  ]
}
```

### 5.2 搜索

```http
GET /api/v1/search?q=拉格朗日&type=ALL&subjectCode=MATH1&sort=relevance&size=20
```

可选参数：

```text
q               必填，1 至 100 字符
type            ALL / LECTURE / KNOWLEDGE_CARD / QUESTION
subjectCode     ALL / MATH1 / CS408
knowledgePointId
sort            relevance / updatedAt / difficulty
cursor          search_after 游标，首屏为空
size            默认 20，最大 50
```

响应示例：

```json
{
  "items": [
    {
      "id": "material:12:3",
      "resultType": "LECTURE",
      "title": "拉格朗日中值定理及应用",
      "titleHighlight": "<em>拉格朗日中值定理</em>及应用",
      "snippet": "……掌握<em>拉格朗日</em>中值定理的适用条件……",
      "subjectCode": "MATH1",
      "subjectName": "数学一",
      "docId": 12,
      "chunkId": 3,
      "pageNo": 12,
      "knowledgePointNames": ["拉格朗日中值定理"],
      "score": 8.61,
      "updatedAt": "2026-11-30T10:30:00+08:00"
    }
  ],
  "nextCursor": "base64-encoded-sort-values",
  "hasMore": true
}
```

### 5.3 拼写纠正

当结果为空且关键词长度为 2 至 20 个字符时，后端使用 Elasticsearch term suggester 返回：

```json
{
  "suggestion": "极限的计算"
}
```

前端显示：

```text
您是不是要找：极限的计算
```

### 5.4 管理端重建索引

```http
POST /api/v1/admin/search/reindex
```

要求：

- 必须有管理员搜索管理权限。
- 使用 `@AuditLog` 记录模块、操作人、requestId 和结果。
- 返回任务 ID 或本次索引数量，不阻塞 HTTP 线程完成全量重建。
- 重建到新版本索引，验证成功后原子切换读别名。

## 6. 索引同步方案

禁止业务代码在同一个事务里同时写 MySQL 和 Elasticsearch，这就是 PPT 中所说的“双写不一致”风险。

本项目使用已有的 Outbox 和 RabbitMQ：

```text
文档发布 / 撤回 / 切片修改 / 题目发布
→ 同一 MySQL 事务写业务数据和 outbox
→ outbox 投递 RabbitMQ
→ search-index-consumer 消费
→ 更新或删除 Elasticsearch 文档
→ 成功后记录消费结果
```

事件类型至少包括：

```text
SEARCH_MATERIAL_UPSERT
SEARCH_MATERIAL_DELETE
SEARCH_QUESTION_UPSERT
SEARCH_QUESTION_DELETE
SEARCH_REINDEX_REQUESTED
```

失败处理：

- 可重试错误进入现有延迟重试队列。
- 超过重试次数进入死信队列并记录日志。
- 搜索索引同步失败不得回滚已经成功发布的知识库文档。
- 管理端提供按知识库、文档或题目重建索引的入口。

当前阶段优先使用 Outbox + RabbitMQ。Canal 属于生产环境增强方案，不作为本周合并阻塞项。

## 7. 单人实施范围与目录

### 7.1 建议代码目录

```text
backend/src/main/java/com/group4/kaoyan/modules/search/
├── controller/SearchController.java
├── controller/SearchAdminController.java
├── service/SearchService.java
├── service/SearchSuggestionService.java
├── service/SearchIndexService.java
├── client/ElasticsearchSearchClient.java
├── consumer/SearchIndexConsumer.java
├── config/SearchProperties.java
└── dto/SearchRequest.java / SearchResultVO.java

backend/src/main/resources/
├── elasticsearch/material-index.json
├── elasticsearch/question-index.json
└── db/migration/V25__search_index_sync.sql

frontend/src/features/search/
├── SearchPage.vue
├── search.api.ts
├── search.types.ts
├── SearchLandingState.vue
├── SearchResultList.vue
├── SearchResultCard.vue
├── SearchFilters.vue
├── SearchSuggestionList.vue
└── components/
    ├── SearchBox.vue
    ├── HighlightText.vue
    └── SearchAsyncState.vue
```

### 7.2 单人实施顺序

由 1 名成员负责全部实现。为了保证过程可检查，仍按以下 5 个里程碑分阶段提交，不要最后一次性提交全部代码。

| 里程碑 | 交付内容 | 完成标准 |
|---|---|---|
| M1 搜索契约 | DTO、接口路径、索引领取、错误码、前端类型 | 前后端字段固定，不再反复改名 |
| M2 ES 基础设施 | Docker 中的 ES、IK、mapping 模板、索引初始化、全量重建 | 能把数一已发布内容写入两个索引 |
| M3 后端搜索 | 搜索、联想、高亮、筛选、BM25、`search_after`、拼写纠正 | 接口测试通过，学生结果只含已发布内容 |
| M4 搜索同步 | Outbox 事件、RabbitMQ 消费者、发布/撤回/修改同步 | 发布和撤回后索引在合理时间内一致 |
| M5 前端与验收 | `/search` 两态页面、组件、URL 状态、异常状态、验收证据 | 构建、测试和 14 条验收用例通过 |

建议按 0.5、1.5、1.5、1.5、1 个工作日安排对应里程碑。实际时间取决于 ES/IK 镜像下载和已有 Outbox 代码复用程度。

单人工作量较大，实现顺序必须是：

```text
先让搜索接口查通
→ 再做高亮和游标分页
→ 再做前端首页和结果页
→ 再接索引同步
→ 最后补联想、纠错和验收证据
```

不要先花大量时间装饰页面，否则后面发现索引字段或接口契约需要调整，会返工。

## 8. 单人 GitHub 操作流程

以下命令在仓库根目录执行。PowerShell、Git Bash 和 macOS/Linux Terminal 均可。

### 8.1 开始前检查

```powershell
git remote -v
git status --short
```

要求：

- 远端必须是 `HeyanAdam/SoftwareEngGroup4`。
- 如果工作区已有其他未提交改动，先单独提交或 stash。
- 禁止直接使用 `git add .`，防止把聊天、推荐、部署等其他成员改动混进搜索 PR。
- 禁止直接向 `main` 推送。

### 8.2 创建唯一功能分支

功能从最新 `main` 开始，不另建多人集成分支：

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c feat/fulltext-search
git push -u origin feat/fulltext-search
```

如果分支已经存在：

```powershell
git switch feat/fulltext-search
git pull --ff-only origin feat/fulltext-search
```

这名成员始终只在这一个搜索分支工作，不切换到其他成员的功能分支。

### 8.3 按里程碑提交

只暂存搜索相关文件。后端搜索接口示例：

```powershell
git add backend/src/main/java/com/group4/kaoyan/modules/search
git add backend/src/test/java/com/group4/kaoyan/modules/search
git commit -m "feat(search): 实现搜索查询、高亮与游标分页"
```

索引同步示例：

```powershell
git add backend/src/main/java/com/group4/kaoyan/modules/search/consumer
git add backend/src/main/resources/elasticsearch
git add deploy/docker-compose.yml
git add deploy/.env.example
git commit -m "feat(search): 增加ES索引与发布状态同步"
```

前端页面示例：

```powershell
git add frontend/src/features/search
git add frontend/src/app/router/index.ts
git add frontend/src/app/layouts/MainLayout.vue
git commit -m "feat(search-ui): 增加资料搜索首页、结果页与高亮"
```

验收文档示例：

```powershell
git add docs/00_项目管理/全文搜索_联调验收记录.md
git add docs/00_项目管理/evidence/fulltext-search
git commit -m "test(search): 补充全文搜索验收记录与证据"
```

提交前检查：

```powershell
git diff --cached --name-only
git diff --cached
git status --short
```

如果看到无关文件，立即取消暂存：

```powershell
git restore --staged <无关文件路径>
```

不要使用 `git reset --hard` 或 `git checkout -- .`。

### 8.4 推送并创建单个 PR

```powershell
git push
```

如果已安装并登录 GitHub CLI：

```powershell
gh pr create --base main --head feat/fulltext-search `
  --title "feat(search): 全文搜索后端接口" `
  --body "## 变更`n- 增加搜索与联想接口`n- 增加ES高亮与search_after分页`n`n## 验证`n- [x] 后端测试通过`n- [x] 仅返回已发布内容"
```

如果未使用 GitHub CLI：

1. 打开 `https://github.com/HeyanAdam/SoftwareEngGroup4`。
2. 点击刚推送的分支。
3. 点击 `Compare & pull request`。
4. Base 选择 `main`。
5. Compare 选择 `feat/fulltext-search`。
6. 填写变更、验证命令、接口示例和截图。
7. PR 标题必须清楚说明这是全文搜索功能。

### 8.5 PR 必填信息

每个 PR 必须包含：

```markdown
## 变更内容
- 本 PR 做了什么

## 接口或页面
- 接口路径 / 页面路由

## 验证命令
- 实际执行的测试命令

## 验证结果
- 通过数量和关键结果

## 截图或请求样例
- 搜索首页 / 结果页 / 空状态 / 高亮 / 筛选

## 未完成项
- 没有则写“无”
```

无测试、无接口样例、无页面截图的功能 PR 不予合并。

### 8.6 同步 `main` 并解决冲突

```powershell
git fetch origin
git switch feat/fulltext-search
git merge origin/main
```

解决冲突后：

```powershell
git add <已解决的文件>
git commit
git push
```

不要删除其他人的修改来“快速解决冲突”。接口字段冲突必须回到共同契约中统一。

### 8.7 合并前检查

PR 作者先自查，再由至少一名组员 Review：

- PR 只改搜索、公共路由和必要的部署文件。
- 没有混入聊天、推荐、知识库导入等其他成员改动。
- 后端测试通过。
- 前端测试和构建通过。
- 搜索路径没有 `LIKE '%关键词%'`。
- 未发布数据不会出现在学生结果中。
- 高亮内容经过清洗。
- 深分页使用 `search_after`。
- PR 附搜索首页、结果页、空状态和移动端截图。

全部检查通过后，由仓库管理员把 `feat/fulltext-search` 合并到 `main`。

## 9. 本地运行与验证

### 9.1 基础设施

索引同步负责人需要在 `deploy/docker-compose.yml` 增加 Elasticsearch 和 IK。要求：

- ES 数据卷持久化。
- 健康检查可用。
- IK 插件在镜像构建或初始化阶段安装。
- 不把 Elasticsearch 端口直接暴露给公网。
- `.env.example` 增加 ES 地址、账号、密码和索引前缀，不提交真实密码。

启动：

```powershell
docker compose -f deploy/docker-compose.yml up -d
```

### 9.2 后端

```powershell
Set-Location backend
mvn test
mvn -DskipTests package
```

如果团队实际使用 Maven Wrapper，则改为仓库提供的 wrapper 命令。

### 9.3 前端

```powershell
Set-Location frontend
npm ci
npm test
npm run build
```

### 9.4 建立索引

优先使用管理接口：

```powershell
curl.exe -X POST "http://localhost:8080/api/v1/admin/search/reindex" `
  -H "Authorization: Bearer <管理员令牌>"
```

当前应至少建立：

- 10 篇已发布资料。
- 74 个资料切片。
- 60 道已发布题目。

实际数量以 Elasticsearch 查询结果和数据库发布状态为准。

## 10. 数一验收用例

当前检查阶段使用数一内容作为已发布数据。搜索功能本身不能写死“数学一”。

| 编号 | 操作 | 预期结果 |
|---|---|---|
| S01 | 搜“拉格朗日中值定理” | 命中知识卡或讲义，标题和摘要高亮 |
| S02 | 搜“二重积分” | 命中二重积分知识卡，显示知识点和页码 |
| S03 | 搜“全概率公式” | 命中概率知识卡 |
| S04 | 搜“二次型” | 命中线性代数专题 |
| S05 | 选择“练习题”筛选 | 只显示已发布题目 |
| S06 | 切换科目和知识点 | 结果更新，URL 同步变化 |
| S07 | 刷新结果页 | 关键词和筛选条件恢复 |
| S08 | 输入不存在的词 | 显示无结果和可执行建议 |
| S09 | 输入近似错词 | 显示“您是不是要找” |
| S10 | 搜索草稿或撤回文档关键词 | 学生结果中不出现该内容 |
| S11 | 连续翻页超过普通页数 | 请求使用 cursor，不返回慢查询或重复结果 |
| S12 | 模拟 ES 不可用 | 页面显示可重试错误，不影响 AI 答疑 |
| S13 | 手机宽度 375px | 筛选进入抽屉，结果单列无横向滚动 |
| S14 | 键盘 Tab 操作 | 搜索框、联想项、筛选和结果按钮可访问 |

### 10.1 后续 408 验证

导入第一批 408 资料后补测：

- `subjectCode=CS408` 能返回 408 资料。
- 数学一和 408 同时搜索时，筛选不会串数据。
- 408 题目搜索结果不暴露答案。
- 现有 `/search` 页面和接口代码无需改业务逻辑，只增加数据与索引入口。

## 11. 日志与审计要求

搜索日志单独分类，不能混进聊天或推荐日志：

```text
search.log
```

至少记录：

```text
requestId
userId
keyword
subjectCode
type
resultCount
costMs
elasticsearchStatus
```

禁止记录：

- 用户密码。
- 完整登录令牌。
- Elasticsearch 密码和 API Key。
- 超出必要范围的用户隐私信息。

索引重建和删除必须写 `sys_audit_log`。

## 12. 与两份 PPT 的最终一致性检查

### 12.1 全文检索 PPT

| PPT 要求 | 本项目最终验收标准 |
|---|---|
| 不用 `LIKE '%kw%'` 硬搜 | 搜索链路只查 ES，不把模糊 SQL 当全文搜索 |
| 倒排索引 | 使用 Elasticsearch，禁止用 MySQL `LIKE` 冒充 |
| 中文分词 | 安装 IK，索引 `ik_max_word`，查询 `ik_smart` |
| 前端防抖 | 联想请求 300 ms 防抖 |
| 下拉联想 | 知识点、标题、最近搜索和热门搜索 |
| 关键字高亮 | 服务端返回标题和摘要高亮，前端安全渲染 |
| 筛选排序下沉 | ES 执行类型、科目、知识点过滤和排序 |
| ES 数据同步 | Outbox + RabbitMQ 消费同步，避免业务双写 |
| BM25 相关度 | 使用 ES 默认 BM25，标题和知识点加权 |
| 深分页 | 使用 `search_after`，不依赖超大 `from + size` |
| 拼写纠错 | 空结果时使用 term suggester 给出“您是不是要找” |
| 不深分页拖垮库 | 翻页游标可复现，无重复和明显延迟增长 |

### 12.2 界面设计 PPT

| PPT 要求 | 本项目最终验收标准 |
|---|---|
| 一致性 | 搜索框、按钮、标签、状态组件全站复用 |
| 视觉层级 | 搜索框是首页主视觉，结果标题优先于摘要和元信息 |
| 栅格与间距 | 桌面左筛选右结果，移动端抽屉筛选；间距使用统一 token |
| 对比度 | 正文对比度不低于 4.5:1，高亮不过度抢眼 |
| 操作反馈 | 加载、成功、空、错误、无权限均有状态 |
| 设计 token | 颜色、字号、圆角、间距使用 CSS 变量 |
| 组件化 | 搜索框、结果卡、筛选、高亮、状态组件可复用 |
| 表单规范 | 搜索框有可访问标签，错误就地说明 |
| 清晰导航 | 侧边栏有“资料搜索”，当前页面高亮 |
| 响应式 | 375、768、1440 三个宽度均检查 |
| 无障碍 | 键盘可操作、状态不只靠颜色、可点区域不小于 44px |

## 13. 交付文件与证据

最终 PR 需要提交到仓库的文档和证据：

```text
docs/00_项目管理/全文搜索_联调验收记录.md
docs/00_项目管理/evidence/fulltext-search/
├── 01-search-home.png
├── 02-search-results-highlight.png
├── 03-search-filter.png
├── 04-search-empty.png
├── 05-search-error.png
├── 06-mobile-search.png
├── elasticsearch-index-count.txt
├── search-api-result.json
├── backend-test.txt
└── frontend-build.txt
```

验收记录必须写清测试日期、执行人、环境、内容数量、通过项、未通过项和已知风险。

## 14. 完成定义

以下全部满足才算全文搜索功能完成：

- 学生能从侧边栏进入 `/search`。
- 搜索前后页面在同一个路由内切换，行为类似百度。
- 搜索框有 300 ms 联想防抖。
- 支持知识点、标题、最近搜索和热门搜索联想。
- 支持标题和摘要服务端高亮。
- 支持类型、科目、知识点筛选和相关度/更新时间排序。
- 分页使用 `search_after`。
- 只返回已审核、已发布内容。
- 题目结果不暴露答案。
- 文档发布、撤回和修改可以通过 Outbox + RabbitMQ 同步 ES。
- ES 故障不影响 AI 答疑主链路，搜索页给出可重试错误。
- 搜索页和结果页覆盖加载、空、错误、无权限状态。
- 当前可用数一数据完成演示，后续 408 数据无需重写搜索业务。
- 后端测试、前端测试、前端构建和端到端验收全部通过。
- 所有改动由单人通过 `feat/fulltext-search` 的单个 PR 合并，不直接提交到 `main`。
