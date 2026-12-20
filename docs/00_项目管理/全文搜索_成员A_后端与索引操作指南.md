# 全文搜索：成员 A 后端与索引操作指南

> **历史记录（2026-12-19）**：本文是全文搜索阶段的设计/操作记录，正文保留历史内容；**当前实现以代码与 [`三任务当前实现索引`](./三任务当前实现索引.md) 为准**。已过时项：前端 `search.mock.ts` 已删除，始终调用真实接口；联想去掉 `RECENT_SEARCH` / `HOT_SEARCH`，只保留 `KNOWLEDGE_POINT` / `DOCUMENT` / `CORRECTION`；`SearchProperties.hotSearchDays` 配置已移除，首页热词为前端静态常量 `HOT_SEARCH_KEYWORDS`；最近搜索仅存本地 `sa_search_recent`；结果抽屉只展示摘要，“开始练习”仅打开抽屉；“问 AI”跳转带的 `q` 当前尚未被 `ChatPage` 消费；旧 `/search` 重定向到 `/learn/docs` 对应路由并保留 query。

> 项目：AI 考研导学系统  
> 角色：全文搜索后端与 Elasticsearch 索引负责人  
> 分支：`feat/search-backend`  
> PR 目标：`integration/fulltext-search`  
> 远端：`https://github.com/HeyanAdam/SoftwareEngGroup4`

开始开发前必须阅读并确认：

- [全文搜索_两人合作契约.md](./全文搜索_两人合作契约.md)
- [全文搜索_两人分工与GitHub操作指南.md](./全文搜索_两人分工与GitHub操作指南.md)
- [全文搜索_单人操作手册与GitHub流程.md](./全文搜索_单人操作手册与GitHub流程.md)

## 1. 你的职责

你负责全文搜索的全部后端与索引能力：

- Elasticsearch 与 IK 的部署配置。
- 资料索引和题目索引 mapping。
- 全量索引重建。
- 搜索、联想、高亮、筛选、拼写纠正和游标分页。
- BM25 相关度和字段加权。
- 只向学生返回已发布内容。
- 文档发布、撤回、修改后的索引同步。
- 搜索后端测试、接口样例和索引证据。

你主要修改：

```text
backend/src/main/java/com/group4/kaoyan/modules/search/**
backend/src/test/java/com/group4/kaoyan/modules/search/**
backend/src/main/resources/elasticsearch/**
backend/src/main/resources/config/
backend/src/main/resources/db/migration/V25__search_index_sync.sql
deploy/docker-compose.yml
deploy/.env.example
backend/pom.xml
```

不要修改：

```text
frontend/src/features/search/**
frontend/src/app/router/index.ts
frontend/src/app/layouts/MainLayout.vue
```

## 2. 开工前检查

```powershell
git remote -v
git status --short
```

要求：

- 远端为 `HeyanAdam/SoftwareEngGroup4`。
- 当前无关改动已经提交或单独 stash。
- 不使用 `git add .`。
- 不直接向 `main` 推送。

与成员 B 对齐以下字段后开始写代码：

```text
q
type
subjectCode
knowledgePointId
sort
cursor
size
items
nextCursor
hasMore
suggestion
titleHighlight
snippet
```

字段以合作契约为准，不临时改名。

## 3. 创建分支

仓库管理员创建集成分支后：

```powershell
git fetch origin
git switch integration/fulltext-search
git pull --ff-only origin integration/fulltext-search
git switch -c feat/search-backend
git push -u origin feat/search-backend
```

## 4. 实施步骤

### 4.1 M1：固定接口 DTO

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

先完成：

```http
GET /api/v1/search
GET /api/v1/search/suggestions
POST /api/v1/admin/search/reindex
```

至少准备以下 JSON 样例发给成员 B：

- 正常结果。
- 空结果。
- 联想结果。
- 参数错误。
- Elasticsearch 不可用。

### 4.2 M2：增加 Elasticsearch 与 IK

修改：

```text
deploy/docker-compose.yml
deploy/.env.example
backend/src/main/resources/config/
backend/pom.xml
```

要求：

- Elasticsearch 固定在团队选定版本。
- IK 插件版本与 Elasticsearch 完全一致。
- 索引数据卷持久化。
- 配置健康检查。
- ES 不可用不能导致 AI 答疑服务无法启动。
- 不提交真实密码或 API Key。

### 4.3 M3：创建索引和 mapping

建议文件：

```text
backend/src/main/resources/elasticsearch/material-index.json
backend/src/main/resources/elasticsearch/question-index.json
```

版本化索引：

```text
kaoyan_material_v1
kaoyan_question_v1
```

读别名：

```text
kaoyan_material_read
kaoyan_question_read
```

资料字段：

```text
id
kbId
docId
chunkId
title
content
subjectCode
subjectName
docType
knowledgePointIds
knowledgePointNames
pageNo
chapter
publishStatus
updatedAt
```

题目字段：

```text
questionId
questionCode
stem
subjectCode
subjectName
type
difficulty
knowledgePointIds
knowledgePointNames
reviewStatus
publishStatus
updatedAt
```

题目答案和解析不得进入学生搜索索引。

分词要求：

- 索引使用 `ik_max_word`。
- 查询使用 `ik_smart`。

### 4.4 M4：实现搜索接口

搜索硬过滤：

```text
资料：publishStatus = PUBLISHED
题目：reviewStatus = APPROVED
      publishStatus = PUBLISHED
```

查询字段：

```text
title^3
knowledgePointNames^2
content
```

实现要求：

- 完整标题短语额外加权。
- 使用 Elasticsearch 默认 BM25。
- 支持 `LECTURE / KNOWLEDGE_CARD / QUESTION` 类型过滤。
- 支持 `subjectCode` 和 `knowledgePointId` 过滤。
- 返回服务端 `titleHighlight` 和多段摘要。
- 高亮标签只允许 `<em>`。
- 摘要最多两段，避免返回整篇文档。
- 分页使用 `search_after`。
- 排序至少包含 `_score desc, updatedAt desc, id asc`。

接口示例：

```http
GET /api/v1/search?q=拉格朗日&type=ALL&subjectCode=MATH1&sort=relevance&size=20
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
  "hasMore": true,
  "suggestion": null
}
```

### 4.5 M5：联想和拼写纠正

联想默认最多 8 条，优先级：

1. 当前用户最近搜索。
2. 知识点名称和别名。
3. 文档标题。
4. 热门搜索。

无结果且关键词长度为 2 至 20 个字符时，使用 Elasticsearch term suggester 返回纠正建议。

### 4.6 M6：全量重建

管理接口：

```http
POST /api/v1/admin/search/reindex
```

要求：

- 必须有管理员权限。
- 使用 `@AuditLog` 记录。
- 新建版本化索引完成重建。
- 校验数量后切换读别名。
- 支持按知识库、文档或题目局部重建。
- 不阻塞 HTTP 请求线程完成全部文档写入。

当前数一目标数据：

```text
资料：10 篇
资料切片：74 个
题目：60 道
```

实际数量以数据库发布状态和 Elasticsearch 查询结果为准。

### 4.7 M7：索引同步

复用现有 Outbox + RabbitMQ：

```text
文档发布/撤回/切片修改/题目发布
→ 业务数据和 outbox 同事务
→ RabbitMQ
→ SearchIndexConsumer
→ ES upsert/delete
```

至少支持：

```text
SEARCH_MATERIAL_UPSERT
SEARCH_MATERIAL_DELETE
SEARCH_QUESTION_UPSERT
SEARCH_QUESTION_DELETE
SEARCH_REINDEX_REQUESTED
```

要求：

- 消费者幂等。
- 可重试错误进入延迟重试队列。
- 超限进入死信并记录日志。
- 搜索同步失败不能回滚已经成功发布的业务数据。
- 撤回文档必须从学生可搜索范围移除。

## 5. 后端测试

至少覆盖：

- 空关键词。
- 中文分词命中。
- 标题加权和 BM25 相关度。
- 类型、科目、知识点过滤。
- 草稿文档不返回。
- 撤回文档不返回。
- 未审核题目不返回。
- 题目答案和解析不在索引。
- 服务端高亮标签正确。
- `search_after` 不重复、不乱序。
- 非法游标。
- 拼写纠正。
- Elasticsearch 不可用时的错误映射。
- 索引 upsert 和 delete。

执行：

```powershell
Set-Location backend
mvn test
mvn -DskipTests package
```

如果团队使用 Maven Wrapper，则以仓库实际提供的 wrapper 命令为准。

## 6. 给成员 B 的交付

每完成一个可用接口，在组内发送：

```text
接口地址：
请求参数：
正常响应：
空结果响应：
错误响应：
测试关键词：
索引条数：
已知限制：
```

数一联调关键词至少提供：

```text
拉格朗日中值定理
二重积分
全概率公式
二次型
极限
```

未完成真实接口前，不要求成员 B 等你全部完成；但必须尽早提供稳定契约和 mock JSON。

## 7. Git 提交

只暂存后端与索引相关文件。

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

提交前检查：

```powershell
git diff --cached --name-only
git status --short
```

看到前端、聊天、推荐或知识库导入的无关文件时，先取消暂存：

```powershell
git restore --staged <无关文件路径>
```

不要使用 `git reset --hard` 或 `git checkout -- .`。

## 8. GitHub PR

```powershell
git push
```

使用 GitHub CLI：

```powershell
gh pr create `
  --base integration/fulltext-search `
  --head feat/search-backend `
  --title "feat(search): 全文搜索后端与索引" `
  --body "## 变更`n- 搜索、联想、高亮、筛选与纠错`n- ES索引与IK`n- Outbox索引同步`n`n## 验证`n- [x] mvn test`n- [x] 索引重建`n- [x] 仅返回已发布内容"
```

网页操作：

```text
Base: integration/fulltext-search
Compare: feat/search-backend
```

PR 必须附：

- 接口请求和响应样例。
- 发布过滤说明。
- `mvn test` 结果。
- 索引数量。
- 同步、重试和死信说明。
- 未完成项。

## 9. 完成标准

- Elasticsearch 和 IK 可启动。
- 两个索引及读别名可用。
- 搜索、联想、高亮、筛选和纠错可用。
- BM25 与标题加权生效。
- 深分页使用 `search_after`。
- 学生只返回已审核发布内容。
- 文档发布、撤回和修改可同步。
- 题目搜索结果不含答案。
- 后端测试通过。
- 已向成员 B 提供真实接口和响应样例。
- PR 已合并到 `integration/fulltext-search`。

## 10. 最终 PPT 验收责任

A 主责：

- 不使用 `LIKE '%关键词%'`。
- 倒排索引。
- IK 分词。
- Outbox + RabbitMQ 同步。
- BM25 和标题加权。
- `search_after`。
- 发布、审核和权限过滤。

A 与 B 共同验收：

- 300 ms 防抖。
- 联想。
- 高亮。
- 拼写纠正。
- 错误状态和端到端页面。
