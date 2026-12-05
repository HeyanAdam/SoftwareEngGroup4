# 全文搜索 · 成员 A 交付说明

## 1. 交付范围

本分支完成成员 A 的全部后端与索引工作：

- Elasticsearch 8.15.3 + IK 8.15.3 单节点部署配置；
- 资料索引 `kaoyan_material_v1`、题目索引 `kaoyan_question_v1` 的严格 mapping；
- `GET /api/v1/search`：资料/题目多索引检索、字段权重、短语加权、服务端高亮、科目/类型/知识点筛选、`search_after` 游标；
- `GET /api/v1/search/suggestions`：最近搜索、知识点、文档标题、热门搜索、拼写纠正；
- `POST /api/v1/admin/search/reindex`：全量版本化重建、条数校验、原子切换读写别名，以及单文档/单题/单知识库局部重建；
- Outbox + RabbitMQ 增量同步：发布/撤回/元数据/切片/题库变更自动写索引，失败延迟重试 3 次后进死信；
- `V24__search_index_sync.sql`：搜索历史表与 `search:read` 权限；
- 搜索模块单元测试与真实 ES+IK 联调测试。

## 2. 关键文件

```
backend/src/main/java/com/group4/kaoyan/modules/search/
  SearchConstants.java / SearchProperties.java
  client/ElasticsearchSearchClient.java
  config/SearchClientConfig.java / SearchReindexConfig.java
  controller/SearchController.java / SuggestionController.java / SearchAdminController.java
  dto/... / entity/SearchHistory.java / mapper/SearchHistoryMapper.java
  service/SearchService.java / SearchIndexService.java / SearchIndexDocumentFactory.java
  service/SearchReindexService.java / SuggestionService.java / SearchHistoryService.java
  sync/SearchSyncEvent.java / SearchIndexSyncProducer.java / SearchIndexSyncConsumer.java

backend/src/main/resources/elasticsearch/kaoyan_material_v1.json
backend/src/main/resources/elasticsearch/kaoyan_question_v1.json
backend/src/main/resources/db/migration/V24__search_index_sync.sql
deploy/elasticsearch/Dockerfile
deploy/docker-compose.yml
deploy/.env.example
```

业务挂钩：

- `DocumentAdminService`：发布、撤回、元数据修改、知识点绑定、切片编辑；
- `KnowledgeService`：删除文档、删除知识库；
- `QuestionAdminService`：题目修改、审核、发布、删除、批量导入。

## 3. 查询契约实现

- 关键词：1–100 字符，`q` 必填；
- `type`：`ALL/LECTURE/KNOWLEDGE_CARD/QUESTION`；
- `subjectCode`：`ALL/MATH1`；
- `knowledgePointId`：可选，`term` 精确过滤；
- `sort`：`relevance/updatedAt/difficulty`，大小写不敏感；
- `size`：默认 20，最大 50；
- `cursor`：首屏为空，下一页传上一页 `nextCursor`；`search_after` 固定三段排序，资料/题目混合翻页不重复。

查询结构：

- 资料分支：`title^3`、`knowledgePointNames^2`、`content` 的 `multi_match` 负责召回；
- 题目分支：`stem^3`、`knowledgePointNames^2`；
- `match_phrase` 仅作为 `should` 额外 boost 5，不充当硬性条件。否则 IK `ik_max_word` 建索引、`ik_smart` 查询时，“二次型”会被拆成不同位置，导致误判为无结果；
- 硬过滤：资料 `PUBLISHED`；题目额外 `APPROVED`；
- 高亮只保留 `<em>`，并丢弃 `script/style/iframe` 内容；
- 空结果时调用 ES term suggester 返回纠错词；
- ES 未启用、索引/别名未初始化、连接失败统一 503。

## 4. 索引与同步

- 资料只索引 `publishStatus=PUBLISHED` 且 `activeContentVersion` 对应版本的切片；
- 题目只索引 `APPROVED + PUBLISHED + 至少一个 PRIMARY 知识点`，答案/解析不写入索引；
- 全量重建写入带时间戳的新索引，`_count` 校验通过后一次 `_aliases` 请求原子切换读写别名；旧索引保留用于回滚；
- 增量同步按 `docId/questionId/kbId` 直接写写别名，先删旧文档再 bulk；
- Outbox 与业务写库同事务，事件投递失败由既有 Outbox 重试；消费失败前 3 次进入 `kaoyan.search.index.retry.queue`，30 秒后回主队列，超限进 `kaoyan.search.index.dlq`。

## 5. 验证结果

在云主机 `vm` 上使用 JDK 17 + Maven 3.9.9：

```bash
mvn test
# Tests run: 448, Failures: 0, Errors: 0, Skipped: 7
# BUILD SUCCESS

mvn -DskipTests package
# backend/target/kaoyan-backend-1.0.0.jar 约 170 MB
```

真实 Elasticsearch 8.15.3 + IK 8.15.3：

```bash
SEARCH_ES_IT=true mvn -Dtest=SearchEsIntegrationTest test
# Tests run: 4, Failures: 0, Errors: 0
```

联调覆盖：

- 全量重建 ALL：资料 5 条、题目 2 条，读写别名一致；
- 五个验收关键词全部命中且带 `<em>` 高亮：拉格朗日中值定理、二重积分、全概率公式、二次型、极限；
- 题目/资料类型隔离、MATH1 科目过滤、知识点过滤；
- `updatedAt` 排序下的 `search_after` 翻页。

> 说明：`vm` 上未安装 MySQL/RabbitMQ/Redis，因此未启动完整后端做 HTTP 层联调；搜索链路的 ES 建索引、查询、高亮、筛选、游标已用真实 ES 验证。完整 `mvn test` 不依赖外部中间件。

## 6. 部署方式

```bash
cd deploy
cp .env.example .env
# 按需修改 ELASTICSEARCH_HTTP_PORT / ES_JAVA_OPTS
docker compose build elasticsearch
docker compose up -d elasticsearch
curl http://localhost:9200
```

首次启动后调用管理端重建：

```bash
curl -X POST http://localhost:8080/api/v1/admin/search/reindex \
  -H "Authorization: <管理员 token>" \
  -H "Content-Type: application/json" \
  -d '{"target":"ALL"}'
```

## 7. 已知边界

- `type=ALL` 要求资料与题目两个读别名都存在；首次只重建单一目标时，需再重建另一个目标后才能 ALL 搜索；
- `reindex(ALL)` 先资料后题目，题目重建失败会留下“资料已切换、题目未切换”的部分成功状态，需要重跑 ALL 修复；
- `ALL` 的拼写纠正目前只查资料索引 `title`，题目纠错覆盖不足；
- 分支与 PR 因当前环境无有效 GitHub 推送凭据未创建；代码已完成本地提交，可凭有效凭据推送 `feat/search-backend` 并以 `integration/fulltext-search` 为 base 建 PR。
