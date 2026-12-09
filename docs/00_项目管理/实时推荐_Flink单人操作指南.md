# 实时推荐：Flink 单人操作指南

> 项目：AI 考研导学系统  
> 目标：埋点采集 → Kafka 行为流 → Flink 实时画像 → 后台规则推荐 → WebSocket 推送  
> 开发模式：1 名成员负责前端埋点、Spring Boot、Flink 和验收  
> 分支：`feat/realtime-flink-recommendation`  
> 合并目标：`main`  
> 远端：`https://github.com/HeyanAdam/SoftwareEngGroup4`

## 1. 最终交付

完成后必须形成以下闭环：

```text
学生操作
→ 前端或后端产生学习事件
→ Spring Boot 校验并保存 learning_event
→ 同一事务写 stream_event_outbox
→ Outbox 发布 Kafka
→ Flink 按 userId + knowledgePointId 更新实时画像
→ Flink 写入 Redis 和 realtime_user_profile
→ Flink 发布 profile.updated
→ Spring Boot 推荐消费者读取画像
→ RecommendationEngine 从已发布题库中选题
→ 保存 user_recommendation
→ WebSocket 推送 recommendation.updated
→ 前端推荐栏更新
```

DeepSeek 只负责 AI 答疑内容，不参与行为采集、用户画像和推荐排序。

## 2. 当前项目可复用的能力

已有：

- `learning_event`：学习事件表。
- `user_knowledge_state`：旧版知识点状态。
- `LearningEventService`：事件幂等写入。
- `KnowledgeStateService`：困惑度和掌握度规则。
- `RecommendationEngine`：推荐场景编排。
- `QuestionRecommendationService`：候选题过滤和排序。
- `RecommendationService`：推荐落库与 WebSocket 推送。
- Outbox、RabbitMQ、Redis、WebSocket 基础设施。
- `chatCoach.ts` 中的推荐曝光、点击、采纳和忽略埋点位置。

目前缺少：

- 前端真实埋点上报接口。
- Kafka。
- Flink 作业。
- 实时画像表和 Redis 画像。
- `profile.updated` 到推荐服务的消费链路。
- Kafka 和 Flink 的故障、重启、重复事件验收。

## 3. 不要做的方案

- 不把埋点直接发送给 DeepSeek。
- 不在浏览器中计算推荐。
- 不在每次 AI 回答后同步调用 DeepSeek 生成推荐题。
- 不让 Flink 直接调用 DeepSeek。
- 不把行为事件塞进现有聊天回答队列。
- 不把 Redis 当唯一数据源；MySQL 仍需保留画像快照和推荐历史。
- 不用纯 `@Async` 代替 Flink。

## 4. 职责划分

### 4.1 前端负责

- 生成 `eventId`。
- 维护会话 `sessionId`。
- 采集点击、曝光、搜索、资料查看等客户端行为。
- 批量上报并失败重试。
- 页面隐藏时补发。
- 接收 `recommendation.updated` 并更新推荐栏。

### 4.2 Spring Boot 负责

- 从登录态注入 `userId`。
- 校验客户端允许上报的事件类型。
- 幂等写入 `learning_event`。
- 同一事务写 Kafka Outbox。
- 将后端业务事实写入同一事件流。
- 消费 `profile.updated`。
- 计算和保存推荐。
- 通过 WebSocket 推送推荐。

### 4.3 Flink 负责

- 消费 Kafka 行为事件。
- 按用户和知识点维护状态。
- 计算短期提问、重复提问、答错、正确率和活跃度。
- 计算掌握度和困惑度。
- 输出实时画像到 Redis 和 MySQL。
- 发布 `profile.updated`。

Flink 不负责题库业务查询、WebSocket 推送和页面展示。

## 5. 埋点事件设计

### 5.1 客户端事件

客户端只允许上报 UI 和交互事实：

```text
SEARCH_SUBMITTED
DOCUMENT_VIEWED
RECOMMENDATION_IMPRESSION
RECOMMENDATION_CLICKED
RECOMMENDATION_ACCEPTED
RECOMMENDATION_DISMISSED
```

### 5.2 后端业务事件

以下事件必须由服务端确认后写入，前端不能直接伪造：

```text
CHAT_QUESTION_ASKED
CHAT_FOLLOW_UP
ANSWER_HELPFUL
ANSWER_NOT_HELPFUL
EXERCISE_STARTED
EXERCISE_CORRECT
EXERCISE_WRONG
TASK_COMPLETED
```

### 5.3 统一消息体

```json
{
  "eventId": "evt-uuid",
  "userId": 7,
  "sessionId": "session-uuid",
  "eventType": "RECOMMENDATION_CLICKED",
  "occurredAt": "2026-12-02T10:30:00+08:00",
  "subjectCode": "MATH1",
  "knowledgePointId": 18,
  "resourceType": "RECOMMENDATION",
  "resourceId": 55,
  "durationMs": 0,
  "metadata": {
    "scene": "CHAT"
  }
}
```

服务端接收客户端请求时不能相信请求体中的 `userId`，必须使用当前登录用户覆盖。

## 6. 前端埋点操作

### 6.1 新增目录

```text
frontend/src/features/learning-events/
├── event.types.ts
├── event.api.ts
├── tracker.ts
└── __tests__/tracker.spec.ts
```

### 6.2 批量上报接口

```http
POST /api/v1/learning-events/batch
```

```json
{
  "sessionId": "session-uuid",
  "events": [
    {
      "eventId": "evt-uuid",
      "eventType": "RECOMMENDATION_IMPRESSION",
      "occurredAt": "2026-12-02T10:30:00+08:00",
      "subjectCode": "MATH1",
      "knowledgePointId": 18,
      "resourceType": "RECOMMENDATION",
      "resourceId": 55,
      "metadata": {}
    }
  ]
}
```

### 6.3 客户端队列

要求：

- 单次最多 20 条。
- 每 3 秒尝试发送一次。
- 失败指数退避。
- `visibilitychange` 和 `pagehide` 时使用 `sendBeacon` 补发。
- 上报失败不能影响页面主流程。
- `eventId` 使用 `crypto.randomUUID()`。
- 推荐曝光在同一个会话内只上报一次。

### 6.4 接入现有推荐事件

当前 `frontend/src/features/chat/chatCoach.ts` 的 `trackCoachEvent` 只派发浏览器事件。改为：

```text
trackCoachEvent
→ 标准化事件
→ learning tracker 入队
→ 批量上报后端
```

保留浏览器 `CustomEvent` 可用于本地调试，但不能把 LocalStorage 或浏览器事件当成正式埋点存储。

### 6.5 接入位置

- 推荐曝光：卡片真正显示后上报一次。
- 推荐点击：打开预览或练习前。
- 推荐采纳：请求成功前记录意图，失败后不伪造成功。
- 推荐忽略：后端请求成功后记录。
- 搜索提交：进入搜索结果页后。
- 资料查看：打开命中详情后。

## 7. 后端事件采集

### 7.1 新增接口

```text
POST /api/v1/learning-events/batch
```

建议目录：

```text
backend/src/main/java/com/group4/kaoyan/modules/learning/
├── controller/LearningEventIngestionController.java
├── dto/LearningEventBatchRequest.java
├── dto/LearningEventRequest.java
├── service/LearningEventIngestionService.java
├── service/LearningStreamEventPublisher.java
└── validator/ClientLearningEventValidator.java
```

### 7.2 校验

- 批次不能为空，单批最多 20 条。
- `eventId` 必填且不超过约定长度。
- `occurredAt` 不能晚于当前时间 5 分钟。
- 只允许客户端事件白名单。
- 资源归属需要校验。
- 字符串长度受限。
- 相同用户和相同 `eventId` 只处理一次。

### 7.3 事务与幂等

```text
开始事务
→ 写 learning_event
→ 写 stream_event_outbox
→ 提交事务
```

`learning_event.idempotency_key` 可使用事件 ID：

```text
CLIENT:{eventId}
```

后端业务事件可使用业务幂等键：

```text
MESSAGE:{messageId}:QUESTION_ASKED
ATTEMPT:{attemptId}:EXERCISE_WRONG
```

### 7.4 后端业务事件接入

复用现有事件产生位置：

- 聊天问题：`ChatStreamService` 完成用户消息落库后。
- 答题结果：`QuestionPracticeService` 提交答案后。
- 任务完成：`StudyTaskService` 完成状态更新后。
- 回答反馈：`LearningFeedbackController` 得到明确 true/false 后。

这些事件由后端生成，不通过公开客户端接口。

## 8. Kafka Outbox

现有 `sys_message_outbox` 面向 RabbitMQ，不建议直接改动现有行为。为降低风险，新增独立的 Kafka Outbox。

### 8.1 数据库迁移

建议迁移：

```text
backend/src/main/resources/db/migration/V25__flink_realtime_recommendation.sql
```

新增表：

```text
stream_event_outbox
```

字段：

```text
id
event_id UNIQUE
topic
partition_key
message_type
payload_json
status
retry_count
next_retry_at
last_error
published_at
create_time
update_time
```

新增画像投影表：

```text
realtime_user_profile
```

字段：

```text
user_id
subject_code
knowledge_point_id
mastery_score
confusion_score
question_count_5m
wrong_count_30m
correct_rate_7d
recommendation_click_rate
last_active_at
profile_version
create_time
update_time
UNIQUE(user_id, subject_code, knowledge_point_id)
```

保留现有 `user_knowledge_state` 作为兼容数据，不要在首次接入时删除。

### 8.2 Outbox 发布器

新增定时发布器：

```text
每 500 ms 查询 PENDING 或到期 RETRY_WAIT
→ 发送 Kafka
→ 标记 PUBLISHED
→ 失败则增加 retry_count 和 last_error
```

要求：

- 严格按 `event_id` 幂等。
- 单个事务只发布一批。
- 发送失败不能删除事件。
- 超过最大重试次数标记 FAILED 并记录日志。
- 日志写入独立 `recommendation.log`。

### 8.3 Kafka Topic

```text
kaoyan.learning-events.v1
```

消息 Key：

```text
userId
```

分区数：

```text
开发环境建议 3，最小可以是 1
```

消息必须包含：

```text
eventId
userId
eventType
occurredAt
knowledgePointId
subjectCode
resourceType
resourceId
```

## 9. Kafka 与 Flink 部署

### 9.1 服务

在 `deploy/docker-compose.yml` 增加：

```text
kafka
flink-jobmanager
flink-taskmanager
```

保留现有：

```text
mysql
redis
rabbitmq
milvus
```

Kafka 和 Flink 只用于实时行为流；RabbitMQ 继续用于文档解析和聊天异步任务。

### 9.2 端口

```text
Kafka 宿主机       9092
Flink Web UI       8081
Backend            8080
Frontend           5173
```

### 9.3 持久化

- Kafka 数据和 Flink Checkpoint 使用 Docker Volume。
- Flink Checkpoint 间隔建议 30 秒。
- 作业升级前创建 Savepoint。
- 小规模开发允许使用内存 State Backend；作业规模增加后再切换 RocksDB。

### 9.4 Maven 模块

不要将 Flink 依赖加入 Spring Boot 主后端。单独创建：

```text
stream-jobs/realtime-recommendation/
├── pom.xml
└── src/
    ├── main/java/com/group4/kaoyan/stream/
    │   ├── LearningEventJob.java
    │   ├── model/LearningEvent.java
    │   ├── model/UserLearningProfile.java
    │   ├── function/LearningProfileProcessFunction.java
    │   ├── sink/RedisProfileSink.java
    │   └── sink/ProfileUpdatedKafkaSink.java
    └── test/java/com/group4/kaoyan/stream/
```

Flink、Kafka Connector 和 Java 版本必须在同一个模块中锁定。Spring Boot 后端通过 `spring-kafka` 只负责生产事件和消费画像更新，不引入 Flink 运行时。

## 10. Flink 作业

### 10.1 数据源

```text
KafkaSource<LearningEvent>
topic = kaoyan.learning-events.v1
startingOffsets = committed
watermark = bounded-out-of-orderness 5s
```

### 10.2 去重

使用 Flink Keyed State：

```text
key = userId + eventId
state = 已处理标记
TTL = 1 小时
```

数据库已经用 `idempotency_key` 防重，Flink 去重用于防止 Kafka 重放造成画像重复更新。

### 10.3 分区

```java
stream
    .keyBy(event -> event.userId() + ":" + event.knowledgePointId())
    .process(new LearningProfileProcessFunction());
```

### 10.4 画像状态

每个用户和知识点维护：

```text
masteryScore
confusionScore
questionTimestamps
wrongTimestamps
correctTimestamps
recommendationImpressions
recommendationClicks
lastActiveAt
profileVersion
```

时间戳列表只保留计算窗口需要的数据：

- 提问保留最近 5 分钟。
- 答错保留最近 30 分钟。
- 正确和错误记录保留最近 7 天。

Flink State 使用 TTL，避免长期无活跃用户占用内存。

### 10.5 更新规则

可直接参考现有 `KnowledgeStateService`：

```text
首次提问            困惑度 +0.05
5 分钟内重复提问    困惑度 +0.15
回答没帮助          困惑度 +0.20
首次答错            困惑度 +0.25
重复答错            困惑度 +0.35
答对                掌握度 +0.10
7 天未学习          困惑度 ×0.80
14 天未学习         困惑度 ×0.60
```

所有分数限制在 `[0, 1]`，保留 4 位小数。

### 10.6 输出节流

不要每一条事件都推送推荐。Flink 更新画像状态后：

- 每个用户和知识点最多每 5 秒输出一次画像。
- 如果事件没有改变掌握度或困惑度，仍然可以更新活跃时间，但不触发新推荐。
- `profileVersion` 每次有效画像变化后递增。

### 10.7 Redis

Key：

```text
learning:profile:{userId}:{subjectCode}:{knowledgePointId}
```

Value：

```json
{
  "userId": 7,
  "subjectCode": "MATH1",
  "knowledgePointId": 18,
  "masteryScore": 0.42,
  "confusionScore": 0.65,
  "questionCount5m": 2,
  "wrongCount30m": 3,
  "correctRate7d": 0.45,
  "recommendationClickRate": 0.30,
  "lastActiveAt": "2026-12-02T10:31:00+08:00",
  "profileVersion": 12
}
```

TTL：

```text
30 天
```

### 10.8 MySQL

Redis 写入后，异步 upsert 到 `realtime_user_profile`。

Sink 失败不能悄悄丢数据。允许至少一次投递，依靠唯一键和 `profile_version` 幂等更新。

### 10.9 画像更新 Topic

```text
kaoyan.profile-updated.v1
```

消息 Key：

```text
userId
```

```json
{
  "eventId": "profile-uuid",
  "userId": 7,
  "subjectCode": "MATH1",
  "knowledgePointId": 18,
  "profileVersion": 12,
  "updatedAt": "2026-12-02T10:31:00+08:00"
}
```

## 11. 后台推荐计算

### 11.1 推荐消费者

新增：

```text
backend/src/main/java/com/group4/kaoyan/modules/recommendation/stream/
├── ProfileUpdatedConsumer.java
└── RealtimeRecommendationService.java
```

处理流程：

```text
收到 profile.updated
→ 从 Redis 读取完整画像，失败时回退 MySQL
→ 校验 userId、科目和知识点
→ 检查 30 秒推荐节流
→ 查找高困惑、低掌握度知识点
→ 查询已发布候选题
→ 过滤最近 7 天做过的题
→ 过滤最近 24 小时推荐过的题
→ 计算推荐分
→ 保存最多 3 条推荐
→ 通过 WebSocket 推送
```

### 11.2 推荐分数

使用可解释的规则：

```text
总分 =
知识点薄弱程度 × 0.35
+ 短期困惑程度 × 0.25
+ 错误率匹配 × 0.15
+ 难度适配 × 0.10
+ 新鲜度 × 0.10
+ 推荐多样性 × 0.05
```

定义：

```text
知识点薄弱程度 = 1 - masteryScore
短期困惑程度 = confusionScore
错误率匹配 = 1 - correctRate7d
难度适配 = 当前掌握度对应的 EASY/MEDIUM/HARD
新鲜度 = 最近未做、未推荐
推荐多样性 = 与最近推荐知识点不同
```

### 11.3 去重与冷却

继续使用现有推荐去重能力：

- 同知识点 24 小时冷却。
- 同题目 7 天内不重复。
- 同一题 24 小时内不重复推荐。
- 同一用户和知识点 30 秒内最多触发一次推荐。
- 推荐内容没有变化时只更新版本，不重复推送相同卡片。

### 11.4 WebSocket

复用：

```text
recommendation.updated
```

数据增加实时画像上下文：

```json
{
  "scene": "REALTIME_PROFILE",
  "contextType": "KNOWLEDGE_POINT",
  "contextId": 18,
  "reason": "最近连续答错，建议巩固极限基础题型",
  "items": []
}
```

前端只接受当前用户和有效上下文，不跨会话污染推荐栏。

### 11.5 旧链路开关

当前 `ChatAnswerCompletedListener` 会直接生成推荐。接入 Flink 后必须避免双重推荐。

增加配置：

```text
realtime-recommendation.enabled=true
```

开启时：

- 旧的 `ChatAnswerCompletedListener` 只写学习事件，不直接生成推荐。
- 新推荐统一由 `profile.updated` 消费者触发。

关闭时：

- 回退到现有 `RecommendationService.generateAndPushChat`。

两种模式不能同时生成两批推荐。

## 12. 验收准备

当前数一数据可作为演示：

```text
10 份已发布资料
74 个文档切片
60 道已发布题目
25 个叶子知识点
```

建议选择“极限”或“拉格朗日中值定理”作为演示知识点。

## 13. 验收用例

| 编号 | 操作 | 预期 |
|---|---|---|
| R01 | 发送一条 `CHAT_QUESTION_ASKED` | Kafka 收到事件，Flink 消费 |
| R02 | Redis 查询该用户画像 | 5 秒内出现最新 profile |
| R03 | 同一知识点 5 分钟内重复提问 | 困惑度上升 |
| R04 | 连续答错该知识点 | 推荐同知识点基础练习 |
| R05 | 答对后继续学习 | 推荐难度或知识点发生变化 |
| R06 | 重复发送相同 `eventId` | 画像不重复计算 |
| R07 | 推荐曝光、点击、采纳 | Profile 交互指标更新 |
| R08 | 同知识点 30 秒多次事件 | 最多触发一次新推荐 |
| R09 | 停止 Kafka | 事件保留在 Outbox |
| R10 | 停止 Flink | 事件保留在 Kafka，恢复后继续 |
| R11 | Flink 从 Checkpoint 重启 | 画像状态不归零 |
| R12 | 学生已撤回文档或未发布题目 | 不出现在推荐候选中 |

## 14. 监控与日志

新增分类日志：

```text
recommendation.log
```

至少记录：

```text
eventId
userId
eventType
topic
partition
offset
profileVersion
recommendationCount
latencyMs
```

禁止记录：

- 用户密码。
- 完整令牌。
- Kafka 或数据库密码。
- 完整聊天内容，除非业务确有必要且已脱敏。

Flink UI 需要能展示：

- Job 状态。
- Checkpoint 成功时间。
- 输入和输出记录数。
- 重启次数。
- 反压状态。

## 15. Docker 启动

```powershell
docker compose -f deploy/docker-compose.yml up -d
```

查看：

```powershell
docker compose -f deploy/docker-compose.yml ps
```

Flink UI：

```text
http://localhost:8081
```

构建并提交 Flink Job：

```powershell
Set-Location stream-jobs/realtime-recommendation
mvn clean package
docker cp target/realtime-recommendation.jar kaoyan-flink-jobmanager:/tmp/
docker exec kaoyan-flink-jobmanager `
  flink run -d /tmp/realtime-recommendation.jar
```

容器名和 JAR 名以实际 `docker-compose.yml` 和 Maven 配置为准。

## 16. 本地测试

### 16.1 后端

```powershell
Set-Location backend
mvn test
mvn -DskipTests package
```

### 16.2 前端

```powershell
Set-Location frontend
npm ci
npm test
npm run build
```

### 16.3 Flink

```powershell
Set-Location stream-jobs/realtime-recommendation
mvn test
```

测试必须覆盖：

- 事件解析。
- 幂等去重。
- 困惑度和掌握度更新。
- 5 分钟、30 分钟和 7 天状态裁剪。
- 画像输出。
- Checkpoint 恢复。
- Redis Sink 失败重试。

## 17. 演示脚本

检查时按以下顺序演示：

1. 打开 AI 答疑页，选择数一知识点。
2. 连续提问“极限的适用条件是什么”。
3. 展示前端 Network 中的批量埋点请求。
4. 查询 Kafka Topic，展示事件消息。
5. 打开 Flink UI，展示运行中的作业。
6. 查询 Redis，展示 `masteryScore` 和 `confusionScore`。
7. 查询 `realtime_user_profile`，展示画像快照。
8. 展示后端新生成的推荐。
9. 展示 WebSocket 推送和前端推荐栏变化。
10. 重复发送同一 `eventId`，展示计数不增加。
11. 停止 Flink 后产生一条事件，再恢复作业并展示继续消费。

## 18. GitHub 单人流程

### 18.1 创建分支

从最新 `main` 创建，不使用当前其他功能分支：

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c feat/realtime-flink-recommendation
git push -u origin feat/realtime-flink-recommendation
```

### 18.2 分阶段提交

```powershell
git add frontend/src/features/learning-events
git commit -m "feat(recommendation): 增加学习行为埋点上报"

git add backend/src/main/java/com/group4/kaoyan/modules/learning
git add backend/src/main/java/com/group4/kaoyan/modules/recommendation/stream
git commit -m "feat(recommendation): 接入Kafka学习事件流"

git add stream-jobs/realtime-recommendation
git commit -m "feat(recommendation): 增加Flink实时画像作业"

git add deploy/docker-compose.yml
git add deploy/.env.example
git commit -m "feat(recommendation): 部署Kafka与Flink流处理"

git add docs/00_项目管理/实时推荐_Flink验收记录.md
git add docs/00_项目管理/evidence/realtime-flink
git commit -m "test(recommendation): 补充Flink实时推荐验收证据"
```

不要使用 `git add .`。

### 18.3 创建 PR

```powershell
git push
gh pr create `
  --base main `
  --head feat/realtime-flink-recommendation `
  --title "feat(recommendation): Flink实时用户画像与推荐" `
  --body "## 变更`n- 学习行为埋点`n- Kafka事件流`n- Flink实时画像`n- 推荐消费与WebSocket推送`n`n## 验证`n- [x] 后端测试`n- [x] 前端构建`n- [x] Flink Checkpoint`n- [x] 实时推荐闭环"
```

PR 必须附：

- 架构流程图。
- 埋点接口样例。
- Kafka Topic 和消息样例。
- Flink UI 截图。
- Redis 和 MySQL 画像截图。
- WebSocket 推荐推送截图。
- 重复事件和故障恢复证据。
- 已知风险。

## 19. 完成标准

- 前端真实上报学习行为，不再只派发浏览器事件。
- 后端批量接收事件并做身份、类型和幂等校验。
- 事件和 Kafka Outbox 同事务落库。
- Kafka 中存在学习行为和画像更新两类事件。
- Flink 作业能从 Checkpoint 恢复。
- Flink 实时计算画像并写入 Redis 和 MySQL。
- 后台推荐服务消费画像并计算最多三条推荐。
- 推荐只来自已审核、已发布内容。
- WebSocket 能实时更新前端推荐栏。
- 重复事件不重复计分。
- Kafka、Flink、Redis 故障场景有明确行为。
- 旧推荐链路与新链路不会同时生成两批推荐。
- 后端测试、前端测试、Flink 测试和前端构建通过。
- 所有改动通过 `feat/realtime-flink-recommendation` 的单个 PR 合并。
