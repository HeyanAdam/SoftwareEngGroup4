# 全文搜索：两人分工与 GitHub 操作指南

> **历史记录（2026-12-19）**：本文是全文搜索阶段的设计/操作记录，正文保留历史内容；**当前实现以代码与 [`三任务当前实现索引`](./三任务当前实现索引.md) 为准**。已过时项：前端 `search.mock.ts` 已删除，始终调用真实接口；联想去掉 `RECENT_SEARCH` / `HOT_SEARCH`，只保留 `KNOWLEDGE_POINT` / `DOCUMENT` / `CORRECTION`；`SearchProperties.hotSearchDays` 配置已移除，首页热词为前端静态常量 `HOT_SEARCH_KEYWORDS`；最近搜索仅存本地 `sa_search_recent`；结果抽屉只展示摘要，“开始练习”仅打开抽屉；“问 AI”跳转带的 `q` 当前尚未被 `ChatPage` 消费；旧 `/search` 重定向到 `/learn/docs` 对应路由并保留 query。

> 适用项目：AI 考研导学系统  
> 适用成员：成员 A（后端与索引）、成员 B（前端与页面验收）  
> 共同契约：[全文搜索_两人合作契约.md](./全文搜索_两人合作契约.md)  
> 完整技术说明：[全文搜索_单人操作手册与GitHub流程.md](./全文搜索_单人操作手册与GitHub流程.md)

本指南把全文搜索拆成两名成员可并行完成的工作。开始写代码前，两人必须共同阅读并确认合作契约，尤其确认查询参数、响应字段和文件归属。

## 1. 两人最终交付

```text
成员 A
→ Elasticsearch、IK、索引、后端搜索和同步

成员 B
→ 搜索首页、结果页、防抖、联想、高亮、筛选和验收
```

最终页面行为：

```text
侧边栏“资料搜索”
→ /search 显示居中搜索框
→ 搜索后同一页面顶部显示搜索框、筛选栏和结果
```

当前使用数一资料验收，但搜索代码不能写死数学一。

## 2. 开始前的共同准备

### 2.1 同步仓库

两名成员先确认：

```powershell
git remote -v
git status --short
```

远端应为：

```text
https://github.com/HeyanAdam/SoftwareEngGroup4
```

如果本地有其他功能的未提交改动，先提交到自己的工作分支或单独 stash。禁止把无关改动带入全文搜索 PR。

### 2.2 共同确认契约

开工前两人必须确认：

- 搜索参数：`q / type / subjectCode / knowledgePointId / sort / cursor / size`。
- 响应字段：`items / nextCursor / hasMore / suggestion`。
- 结果类型：`LECTURE / KNOWLEDGE_CARD / QUESTION`。
- 高亮字段：`titleHighlight / snippet`。
- 学生过滤条件：资料 `PUBLISHED`，题目 `APPROVED + PUBLISHED`。
- A 只改后端和部署文件，B 只改前端和页面验收文件。

确认后先由仓库管理员创建集成分支。

### 2.3 仓库管理员创建集成分支

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c integration/fulltext-search
git push -u origin integration/fulltext-search
```

已有集成分支时：

```powershell
git switch integration/fulltext-search
git pull --ff-only origin integration/fulltext-search
```

## 3. 成员 A：后端与索引工作指南

### 3.1 创建分支

```powershell
git switch integration/fulltext-search
git pull --ff-only origin integration/fulltext-search
git switch -c feat/search-backend
git push -u origin feat/search-backend
```

### 3.2 第一步：固定 DTO 和接口骨架

先完成接口字段，不急着写复杂查询。

建议目录：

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
└── dto/
```

完成标准：

- `GET /api/v1/search` 有稳定请求和响应 DTO。
- `GET /api/v1/search/suggestions` 有稳定响应 DTO。
- B 可以据此编写 `search.types.ts`。

完成后立即把 JSON 样例发给 B。

### 3.3 第二步：增加 Elasticsearch 与 IK

修改：

```text
deploy/docker-compose.yml
deploy/.env.example
backend/src/main/resources/config/
backend/pom.xml
```

要求：

- Elasticsearch 版本固定。
- IK 插件版本与 Elasticsearch 完全一致。
- 数据卷持久化。
- 健康检查可用。
- 不在仓库中写真实密码。
- 后端配置可以关闭搜索而不影响 AI 答疑启动。

### 3.4 第三步：建立索引 mapping

建议文件：

```text
backend/src/main/resources/elasticsearch/material-index.json
backend/src/main/resources/elasticsearch/question-index.json
```

索引：

```text
kaoyan_material_v1
kaoyan_question_v1
```

别名：

```text
kaoyan_material_read
kaoyan_question_read
```

要求：

- 正文用 `ik_max_word`。
- 查询用 `ik_smart`。
- 标题、知识点名称和正文可搜索。
- 资料和题目都包含 `subjectCode`、知识点、发布状态和更新时间。
- 题目答案和解析不进入学生搜索字段。

### 3.5 第四步：实现搜索查询

必须完成：

- 多字段查询：`title^3`、`knowledgePointNames^2`、`content`。
- 完整标题短语额外加权。
- 默认 BM25 排序。
- `PUBLISHED` 过滤。
- 题目额外过滤 `APPROVED`。
- 类型、科目、知识点过滤。
- `search_after` 游标分页。
- 服务端高亮，只允许 `<em>`。

接口示例：

```http
GET /api/v1/search?q=拉格朗日&type=ALL&subjectCode=MATH1&sort=relevance&size=20
```

### 3.6 第五步：实现联想和纠错

联想优先级：

1. 当前用户最近搜索。
2. 知识点名称和别名。
3. 文档标题。
4. 热门搜索。

联想请求应限制返回数量，默认不超过 8 条。

无结果且关键词为 2 至 20 个字符时，使用 Elasticsearch term suggester 返回一条纠正建议。

### 3.7 第六步：实现索引同步

复用现有 Outbox 和 RabbitMQ：

```text
文档发布/撤回/切片修改/题目发布
→ 业务事务和 outbox 同事务
→ RabbitMQ
→ SearchIndexConsumer
→ ES upsert/delete
```

要求：

- 消费者幂等。
- 可重试错误进入现有延迟重试队列。
- 超限进入死信并记录日志。
- 提供全量重建接口。
- 重建使用新版本索引，验证后切换别名。

### 3.8 第七步：后端测试与交付

至少覆盖：

- 搜索词为空。
- 中文关键词命中。
- 草稿和撤回文档不返回。
- 未审核题目不返回。
- 高亮标签正确。
- `search_after` 不重复、不乱序。
- 拼写纠正。
- ES 不可用时的错误映射。
- 索引 upsert 和 delete。

执行：

```powershell
Set-Location backend
mvn test
mvn -DskipTests package
```

A 向 B 交付：

- 实际接口地址。
- 成功响应样例。
- 空结果响应样例。
- 错误响应样例。
- 数一验收关键词。
- 索引条数证据。

### 3.9 A 的提交

```powershell
git add backend/src/main/java/com/group4/kaoyan/modules/search
git commit -m "feat(search): 实现全文搜索查询与高亮"

git add backend/src/main/resources/elasticsearch
git add deploy/docker-compose.yml
git add deploy/.env.example
git commit -m "feat(search): 增加ES索引与IK配置"

git add backend/src/main/java/com/group4/kaoyan/modules/search/consumer
git commit -m "feat(search): 增加发布状态索引同步"

git add backend/src/test/java/com/group4/kaoyan/modules/search
git commit -m "test(search): 覆盖搜索过滤与游标分页"
```

只提交自己负责的文件，不使用 `git add .`。

## 4. 成员 B：前端与页面工作指南

### 4.1 创建分支

```powershell
git switch integration/fulltext-search
git pull --ff-only origin integration/fulltext-search
git switch -c feat/search-frontend
git push -u origin feat/search-frontend
```

### 4.2 第一步：建立类型与 API 层

建议目录：

```text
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

类型必须遵守共同契约。2026-12-19 更新：前端 mock（`search.mock.ts`）已移除，前端始终调用真实接口；下文若提及 mock，仅作历史记录。

### 4.3 第二步：增加路由和侧边栏入口

只由 B 修改：

```text
frontend/src/app/router/index.ts
frontend/src/app/layouts/MainLayout.vue
```

新增：

```text
路由：/search
导航：资料搜索
```

侧边栏只放入口，不显示搜索结果。

### 4.4 第三步：实现 `/search` 两种状态

无 `q` 参数：

```text
居中搜索框
最近搜索
热门搜索
```

有 `q` 参数：

```text
顶部搜索框
筛选栏
结果数量
结果列表
下一页游标
```

刷新后从 URL 恢复关键词、类型、科目、知识点和排序。

### 4.5 第四步：搜索输入与联想

要求：

- 少于 2 个字符不联想。
- 300 ms 防抖。
- 回车或按钮才提交完整搜索。
- 使用 request sequence 或 `AbortController` 丢弃过期请求。
- 联想支持鼠标和键盘上下选择。
- 输入框有可访问标签。

### 4.6 第五步：结果卡和高亮

资料结果显示：

```text
类型标签
标题
高亮摘要
科目
知识点
页码
查看资料
问 AI
```

题目结果显示：

```text
类型标签
题干预览
难度
知识点
开始练习
```

`titleHighlight` 和 `snippet` 必须经过 `DOMPurify` 清洗。只允许结果中使用 `<em>` 高亮，不能直接在整篇正文上执行正则替换。

### 4.7 第六步：筛选、状态和响应式

筛选：

- 全部资料 / 讲义 / 知识卡 / 练习题。
- 全部 / 数学一 / 408；不存在的科目不展示为空选项。
- 知识点按当前科目加载。
- 排序：相关度 / 最新更新 / 题目难度。

状态：

- 初始。
- 联想加载。
- 结果骨架屏。
- 有结果。
- 无结果。
- 请求失败。
- 无权限。
- 当前科目暂无已发布内容。

响应式：

- 1440：左侧筛选，右侧结果。
- 768：筛选可折叠或抽屉。
- 375：单列结果，无横向滚动。

### 4.8 第七步：测试和验收

至少覆盖：

- URL 恢复关键词和筛选。
- 300 ms 防抖。
- 过期请求不会覆盖新结果。
- 高亮 HTML 被清洗。
- 加载、空、错误状态。
- 搜索结果跳转 AI 答疑。
- 题目结果不显示答案。
- 移动端筛选抽屉。
- 键盘 Tab 操作。

执行：

```powershell
Set-Location frontend
npm ci
npm test
npm run build
```

### 4.9 B 的提交

```powershell
git add frontend/src/features/search
git commit -m "feat(search-ui): 增加搜索首页与结果页"

git add frontend/src/app/router/index.ts
git add frontend/src/app/layouts/MainLayout.vue
git commit -m "feat(search-ui): 增加资料搜索导航入口"

git add docs/00_项目管理/全文搜索_联调验收记录.md
git add docs/00_项目管理/evidence/fulltext-search
git commit -m "test(search): 补充搜索联调与验收证据"
```

只提交自己负责的文件，不使用 `git add .`。

## 5. 两人并行协作方式

### 5.1 推荐并行方式

```text
D1
A 建 ES/IK 和接口 DTO
B 建路由、页面骨架和 mock

D2
A 完成搜索和联想接口
B 完成首页、结果卡和筛选 UI

D3
A 完成游标分页、纠错和同步
B 接真实 API，完成四态和移动端

D4
双方联调数一数据

D5
双方补测试、截图和验收记录
```

### 5.2 接口对齐

A 每完成一个接口，在群里发送：

- 请求 URL。
- 请求参数。
- 成功响应 JSON。
- 空结果 JSON。
- 错误响应 JSON。

B 每完成一次联调，在群里发送：

- 已通过页面。
- 缺少或不符合契约的字段。
- 复现步骤。
- 截图。

### 5.3 不允许的协作方式

- A 和 B 各自定义一套字段名。
- B 等 A 全部完成后才开始页面。
- A 在最后一天才告知接口不可用。
- B 自己修改后端以适配页面。
- A 自己修改前端路由以“顺手修好”。
- 两人共用一个 `git add .` 混提交。

## 6. GitHub PR 流程

### 6.1 A 的 PR

```powershell
git push -u origin feat/search-backend
```

使用 GitHub CLI：

```powershell
gh pr create `
  --base integration/fulltext-search `
  --head feat/search-backend `
  --title "feat(search): 全文搜索后端与索引" `
  --body "## 变更`n- 搜索与联想接口`n- ES索引与IK`n- 发布状态同步`n`n## 验证`n- [x] mvn test`n- [x] 索引重建`n- [x] 仅返回已发布内容"
```

在网页创建 PR 时：

```text
Base: integration/fulltext-search
Compare: feat/search-backend
```

### 6.2 B 的 PR

```powershell
git push -u origin feat/search-frontend
```

```powershell
gh pr create `
  --base integration/fulltext-search `
  --head feat/search-frontend `
  --title "feat(search-ui): 资料搜索页面与交互" `
  --body "## 变更`n- /search 首页与结果页`n- 防抖联想与高亮`n- 筛选和异常状态`n`n## 验证`n- [x] npm test`n- [x] npm run build`n- [x] 375/768/1440截图"
```

在网页创建 PR 时：

```text
Base: integration/fulltext-search
Compare: feat/search-frontend
```

### 6.3 PR 内容要求

A 的 PR 必须附：

- 接口样例。
- 过滤规则。
- `mvn test` 结果。
- 索引数量。
- 同步和重试说明。

### 6.3.1 B 的 PR 必须附

- 首页、结果页、空状态、错误状态截图。
- 防抖和过期请求处理说明。
- `npm test`、`npm run build` 结果。
- 移动端截图。
- 实际联调通过项。

### 6.4 合并顺序

推荐：

```text
1. 合并 A 的接口与基础设施
2. B 同步集成分支
3. B 接真实接口，完成联调 PR
4. 双方共同补验收记录
5. integration/fulltext-search -> main
```

如果 B 的 mock 页面先完成，PR 可以在 A 合并前创建，但必须等 A 合并后完成真实接口联调才能合并。

### 6.5 同步集成分支

A 或 B 在提交最终 PR 前执行：

```powershell
git fetch origin
git switch <自己的分支>
git merge origin/integration/fulltext-search
```

解决冲突后：

```powershell
git add <已解决文件>
git commit
git push
```

不要删除对方代码来快速解决冲突。

## 7. 最终集成 PR

仓库管理员创建：

```text
integration/fulltext-search -> main
```

PR 必须包含：

- A、B 两个功能 PR 的链接。
- 接口联调结果。
- 数一搜索截图。
- 后端测试和前端构建结果。
- 14 条验收用例。
- 408 后续扩展说明。
- 已知风险。

## 8. 数一验收样例

完成联调后，两人共同确认：

| 用例 | 预期 |
|---|---|
| 搜“拉格朗日中值定理” | 标题和摘要高亮 |
| 搜“二重积分” | 命中对应知识卡 |
| 搜“全概率公式” | 命中概率知识卡 |
| 搜“二次型” | 命中线性代数讲义 |
| 筛选“练习题” | 只显示已发布题目 |
| 切换科目或知识点 | 结果与 URL 同步 |
| 刷新结果页 | 条件恢复 |
| 搜索草稿内容 | 学生端不显示 |
| 搜索不存在词 | 空状态和纠错建议 |
| 连续翻页 | 不重复、不乱序 |
| ES 停止 | 前端可重试，AI 答疑不受影响 |
| 375px 页面 | 无横向滚动 |

后续 408 只增加 `subjectCode=CS408` 的数据和索引，不重写搜索模块。

## 9. 完成标准

A 完成：

- 索引和 IK 可运行。
- 搜索、联想、高亮、筛选、纠错、`search_after` 接口可用。
- 发布、撤回、修改可同步。
- 仅返回已审核发布内容。
- 后端测试通过。

B 完成：

- `/search` 两态页面可用。
- 300 ms 防抖和联想可用。
- URL 状态和筛选可用。
- 高亮安全渲染。
- 加载、空、错误、无权限状态完整。
- 前端测试和构建通过。

双方共同完成：

- 数一真实数据联调。
- 14 条验收用例。
- 截图、测试记录和最终 PR。
- `integration/fulltext-search` 合并到 `main`。
