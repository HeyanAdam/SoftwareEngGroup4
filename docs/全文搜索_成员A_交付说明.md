# 全文搜索 · 成员 A 交付说明

## 1. 交付范围

本分支完成成员 A 的全部后端与索引工作：

- Elasticsearch 8.15.3 + IK 8.15.3 单节点部署配置；
- 资料索引 `kaoyan_material_v1`、题目索引 `kaoyan_question_v1` 的严格 mapping；
- `GET /api/v1/search`：资料/题目多索引检索、字段权重、短语加权、服务端高亮、科目/类型/知识点筛选、`search_after` 游标；
- `GET /api/v1/search/suggestions`：最近搜索、知识点、文档标题、热门搜索、拼写纠正；
- `POST /api/v1/admin/search/reindex`：全量版本化重建、条数校验、原子切换读写别名，以及单文档/单题/单知识库局部重建；
- Outbox + RabbitMQ 增量同步：发布/撤回/元数据/切片/题库变更自动写索引，失败延迟重试 3 次后进死信；
- `V25__search_index_sync.sql`：搜索历史表与 `search:read` 权限；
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
backend/src/main/resources/db/migration/V25__search_index_sync.sql
deploy/elasticsearch/Dockerfile
deploy/docker-compose.yml
deploy/.env.example
```

业务挂钩：

- `DocumentAdminService`：发布、撤回、元数据修改、知识点绑定、切片编辑；
- `KnowledgeService`：删除文档、删除知识库；
- `QuestionAdminService`：题目修改、审核、发布、删除、批量导入。

## 3. 查询契约实现

- 关键词：1–100 字符；`q` 空时仅在选定科目（`subjectCode != ALL`）下退化为「按科目浏览」，否则 400；
- `type`：`ALL/LECTURE/KNOWLEDGE_CARD/QUESTION`；
- `subjectCode`：`ALL/MATH1/CS408`（是否真的有资料由 `/api/v1/search/subjects` 返回）；
- `knowledgePointId`：可选，`term` 精确过滤；
- `sort`：`relevance/updatedAt/difficulty`，大小写不敏感；
- `size`：默认 20，最大 50；
- `cursor`：首屏为空，下一页传上一页 `nextCursor`；`search_after` 固定三段排序，资料/题目混合翻页不重复。

查询结构：

- 资料分支：`title^3`、`knowledgePointNames^2`、`content` 的 `multi_match` 负责召回；
- 题目分支：`stem^3`、`knowledgePointNames^2`；
- `match_phrase` 仅作为 `should` 额外 boost 5，不充当硬性条件。否则 IK `ik_max_word` 建索引、`ik_smart` 查询时，“二次型”会被拆成不同位置，导致误判为无结果；
- 硬过滤：资料 `PUBLISHED`；题目额外 `APPROVED`；
- 高亮覆盖 `title`、`stem`、`content`、`knowledgePointNames`；只保留 `<em>`，并丢弃 `script/style/iframe` 内容；
- 每条结果保证标题、摘要、知识点三处至少有一处 `<em>`：ES 分词没命中时用原词兜底，避免「结果有，但看不到命中」；
- 空结果时调用 ES term suggester 返回纠错词；
- 联想（`/search/suggestions`）：内容类联想走 ES completion suggester（`suggest` 字段，`contexts.subject` 按科目在 ES 侧过滤），知识点权重 100、资料标题权重 60；最近搜索/热门搜索仍来自 MySQL，ES 不可用时联想降级不报错；
- 联想项返回 `highlight`（服务端标好用户输入的前缀 `<em>`），前端只做清洗渲染；
- ES 未启用、索引/别名未初始化、连接失败统一 503。

## 4. 索引与同步

- 资料只索引 `publishStatus=PUBLISHED` 且 `activeContentVersion` 对应版本的切片；
- 索引期写入 completion 字段 `suggest`：`input` 为知识点名/资料标题，`weight` 区分优先级，`contexts.subject` 供联想按科目过滤；
- completion 的 `search_analyzer` 用 `keyword`：IK 会把未知词（如「拉格朗日」）拆成单字，用 `ik_smart` 做前缀查询时多字前缀匹配不到，用 `keyword` 才是真正的「整词前缀」语义；
- 题目只索引 `APPROVED + PUBLISHED + 至少一个 PRIMARY 知识点`，答案/解析不写入索引；
- 全量重建写入带时间戳的新索引，`_count` 校验通过后一次 `_aliases` 请求原子切换读写别名；旧索引保留用于回滚；
- 增量同步按 `docId/questionId/kbId` 直接写写别名，先删旧文档再 bulk；
- Outbox 与业务写库同事务，事件投递失败由既有 Outbox 重试；消费失败前 3 次进入 `kaoyan.search.index.retry.queue`，30 秒后回主队列，超限进 `kaoyan.search.index.dlq`。

## 5. 验证结果

在云主机 `vm` 上使用 JDK 17 + Maven 3.9.9：

```bash
mvn test
# Tests run: 492, Failures: 0, Errors: 0, Skipped: 13
# BUILD SUCCESS

mvn -DskipTests package
# backend/target/kaoyan-backend-1.0.0.jar 约 170 MB
```

真实 Elasticsearch 8.15.3 + IK 8.15.3：

```bash
SEARCH_ES_IT=true mvn -Dtest=SearchEsIntegrationTest test
# Tests run: 10, Failures: 0, Errors: 0
```

联调覆盖：

- 全量重建 ALL：资料 5 条、题目 2 条，读写别名一致；
- 五个验收关键词全部命中，且**每一条结果**都至少有一处 `<em>`：拉格朗日中值定理、二重积分、全概率公式、二次型、极限；
- 联想真实走 completion：输入「拉格朗日」命中资料标题，`highlight` 为 `<em>拉格朗日</em>中值定理`，`docId/subjectCode` 从 `_source` 还原；
- 无关键词按科目浏览（`q=""&subjectCode=MATH1`）返回该科目 5 条资料；
- 题目/资料类型隔离、MATH1 科目过滤、知识点过滤；
- `updatedAt` 排序下的 `search_after` 翻页。

> 说明：`vm` 上未安装 MySQL/RabbitMQ/Redis，因此未启动完整后端做 HTTP 层联调；搜索链路的 ES 建索引、查询、高亮、筛选、游标已用真实 ES 验证。完整 `mvn test` 不依赖外部中间件。

## 6. 部署方式

IDEA 的「一键启动」和 `pwsh tools\start-infra.ps1` / `pwsh tools\start-all.ps1`
都会启动 Elasticsearch 8.15.3 + IK（首次自动构建镜像，之后复用本地镜像）。

后端启动后会自动检查 `kaoyan_material_read` 与 `kaoyan_question_read` 别名：
缺失时在后台等待 ES 就绪并自动执行一次全量重建。因此新同学克隆仓库后不需要手工
调用 reindex，只有“数据库在索引建好之后才补导资料”或需要强制刷新时才需要手动重建：

```bash
curl -X POST http://localhost:8080/api/v1/admin/search/reindex \
  -H "Authorization: <管理员 token>" \
  -H "Content-Type: application/json" \
  -d '{"target":"ALL"}'
```

如需关闭启动自动初始化，可设置 `SEARCH_AUTO_INIT=false`。

## 7. 已知边界

- `type=ALL` 要求资料与题目两个读别名都存在；首次只重建单一目标时，需再重建另一个目标后才能 ALL 搜索；
- `reindex(ALL)` 先资料后题目，题目重建失败会留下“资料已切换、题目未切换”的部分成功状态，需要重跑 ALL 修复；
- 错字纠正只做**等长的一次替换/相邻换位**：`中直定理 → 中值定理` 能纠；少字多字（`中定理`）不纠正，避免把正常的半截输入掰成别的词；
- 纠错词表来自 ES 聚合（知识点名 + 资料标题，各取前 500/300 个），词表外的生僻写法纠不出来；
- 索引 mapping 新增了 `suggest` 字段与 `contexts`，**旧索引必须重跑一次全量重建**，否则联想会因缺字段降级为最近/热门搜索；
- completion 是前缀语义：输入「积分」不会联想出「二重积分」，只有输入前缀（「二重」）才会；
- 成员 A 的后端 PR #74 已合入 `integration/fulltext-search`；本轮评审整改在新的 `fix/search-suggest-es` 分支以新 PR 提交。

## 8. 老师评审整改（2026-12-06）

针对《Web全文检索》PPT 与 8 条评语，本轮改动与证据如下。

| # | 评语 | 处理 |
| --- | --- | --- |
| 1 | 高亮覆盖不完整、Mock 静态高亮 | `highlight.fields` 增加 `knowledgePointNames`；`SearchItem` 增加 `knowledgePointIds / knowledgePointHighlights`；标题/摘要/知识点三处无一命中时用原词兜底；新增「每个验收关键词的每条结果都必须有 `<em>`」参数化单测 + 真实 ES 断言 |
| 2 | 「按科目浏览」按钮无效 | `SearchPage` 监听 `selectSubject`；并让后端支持 `q` 为空 + `subjectCode` 的科目浏览（`match_all` + filter），点击后真的列出该科目资料 |
| 3 | 知识点筛选没闭环 | 结果卡与抽屉的知识点改成按钮，点击写 `knowledgePointId` 并重查；无 id 时退化为按名称搜索，不伪造参数 |
| 4 | 联想没用 ES completion | `SuggestionService` 重写：内容联想走 `suggest` 字段 completion（`input/weight/contexts`），一次打资料+题目别名；最近/热门/纠错保持原实现；ES 异常降级 |
| 5 | 联想项没有前缀高亮 | `SuggestionItem.highlight` 由服务端生成（前缀优先、其次首次出现、先转义再包 `<em>`）；前端 `HighlightText` 渲染 |
| 6 | URL 不恢复分页 | `parseSearchQuery/buildSearchLocation` 读写 `cursor` 与 `page`；翻页写 URL，刷新/分享回到同一页；上一页回退到上一页游标 |
| 7 | 「查看资料」名不副实 | 结果卡按钮与抽屉标题改为「查看摘要」/「命中摘要」，抽屉显式说明只展示命中片段，不声称能看正文 |
| 8 | 408 可用性前端写死 | 新增 `GET /api/v1/search/subjects`（按已发布且有切片版本的资料统计），首页与筛选栏的科目入口由它决定；资料导入后自动开放 |

另外修掉的两个真实问题（联调才发现，不是设计推演）：

- completion 不支持 `payload` 字段（ES 报 `unknown field name [payload]`），改用 `contexts` 承载科目，`kind/id` 靠返回文本与 `_source` 的 `title/knowledgePointNames` 对齐；
- completion 定义了 context 后查询必须带 `contexts`，否则 `Missing mandatory contexts`；ALL 科目时把已知科目全部列上。

前端验证：

```bash
npx vue-tsc -b          # 通过
npm run build           # 通过
npx vitest run src/features/search
# Tests 31 passed (31)
```

## 9. 错字容错（2026-12-07）

前端同学反馈：联想能出词，但没有错字包容能力——想搜「中值定理」，把「值」打成「直」，「中直定理」既得不到纠正建议，搜索结果还照常返回一堆弱相关条目。

### 先说结论：不能指望 completion fuzzy

在 ES 8.15.3 上实测，completion suggester 的 `fuzzy` 是按 **UTF-8 字节**算编辑距离的，一个汉字 3 个字节：

```text
索引 input「中值定理」，prefix「中直定理」＋fuzziness 1/2  →  0 条
索引 input「测试丁」，prefix「测试一」＋fuzziness 1        →  命中（两个字只差最后一个字节）
索引 input「北京大学」，prefix「北京大鞋」                 →  0 条
```

也就是说，中文里一次单字替换通常就是 3 次编辑，超过 fuzziness 上限（最大 2），所以老师 PPT 里那种 `fuzzy: {fuzziness: 1}` 的写法对中文基本无效。硬加这个参数只会让代码看起来“做了错字容错”，实际一条都召不回来。

### 改成受控词表 + 字符级编辑距离

新增 `SearchCorrectionService`：

1. 从 ES 聚合出**知识点名 + 资料标题**（`knowledgePointNames.keyword` / `title.keyword`，按 `publishStatus` 与科目过滤），缓存 5 分钟；
2. 对词表里每个词条滑一个与关键词**等长**的窗口，只接受编辑距离为 1（一次替换或一次相邻换位）的窗口——`中直定理` 从「拉格朗日中值定理」里切出「中值定理」；
3. 只做等长替换、不做增删：`全概率` 不会被硬掰成 `全概率公`；
4. 置信度：原词在词表里已经出现（哪怕只是一部分）就不纠；纠正词的文档支持度必须严格高于原词。索引里混进错字词条（`中直定理` 1 条）时，支持度 20 的「中值定理」仍然胜出。

### 接到三条链路上

- `GET /api/v1/search/suggestions`：先返回与输入有字面前缀关系的普通搜索建议，只高亮建议中真实出现的用户输入；受控词表纠错词作为普通建议追加，不再使用“纠错”标签、改动说明或单字高亮；与输入完全相同的错字词条不再回显；
- `GET /api/v1/search`：高置信度纠正词直接成为 `effectiveQuery`，用于 ES 召回、排序和高亮；原错字不再作为 `must` 混入弱相关文档；
- `effectiveQuery` 与 `autoCorrected` 随响应返回；搜索框保留用户原始输入，结果区直接按正确词展示，不额外插入纠错横幅；API 仍支持 `autoCorrect=false` 供调用方明确关闭纠错；
- 受控词表没命中且原词零结果时，term suggester 给出的纠错词也会自动重查一次；
- ES 把连续短语拆成相邻 `<em>` 时，后端与前端都会合并为 `<em>中值定理</em>`，避免显示成“中值”“定理”两块。

### 验证

```bash
mvn test
# Tests run: 492, Failures: 0, Errors: 0, Skipped: 13

SEARCH_ES_IT=true mvn -Dtest=SearchEsIntegrationTest test
# Tests run: 10, Failures: 0, Errors: 0

npx vitest run src/features/search
# Tests 31 passed (31)
```

真实 ES 上的关键断言：

- `search("中直定理")` 返回 `effectiveQuery="中值定理"`、`autoCorrected=true`，结果按「中值定理」召回，标题/知识点使用连续 `<em>中值定理</em>` 高亮；
- `search("中直定理", autoCorrect=false)` 不触发纠错，按用户原词搜索；
- 字面建议与纠错词并存时，字面建议排在前面并高亮用户输入；纠错词「中值定理」只作为普通建议展示，不会把改动的字单独涂色；
- `search("二重积分")`、`search("拉格朗日中值定理")` 这类正确关键词不返回任何纠正。
