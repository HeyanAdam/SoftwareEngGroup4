# 实时推荐 Flink 验收记录

分支：`feat/realtime-flink-recommendation`

基线：`origin/main`（`1e5942b`）

日期：2026-12-03

## 1. 闭环结构

```mermaid
flowchart LR
  UI[前端交互] --> API[Spring Boot 批量埋点接口]
  CHAT[后端聊天/答题/任务事实] --> EVENT[learning_event]
  API --> TX[同一事务]
  EVENT --> TX
  TX --> OUTBOX[stream_event_outbox]
  OUTBOX --> KAFKA[kaoyan.learning-events.v1]
  KAFKA --> FLINK[Flink Keyed State 画像]
  FLINK --> REDIS[Redis 实时画像]
  FLINK --> MYSQL[realtime_user_profile]
  FLINK --> PROFILE[kaoyan.profile-updated.v1]
  PROFILE --> BACKEND[Spring Boot 画像消费者]
  BACKEND --> RULE[题库候选与规则排序]
  RULE --> WS[recommendation.updated]
  WS --> UI
```

DeepSeek 只继续负责答疑；行为采集、画像和推荐排序均不调用 DeepSeek。

## 2. 已实现能力

- 前端 `learning-events` 真实批量队列：单批 20 条、3 秒发送、失败指数退避、
  会话曝光去重、`visibilitychange/pagehide` 补发。
- `trackCoachEvent` 已从仅派发浏览器事件改为同时进入真实上报队列。
- `POST /api/v1/learning-events/batch` 使用登录态覆盖 `userId`，只允许客户端
  白名单事件，并校验时间、长度、metadata、知识点与推荐资源归属。
- `learning_event` 与 `stream_event_outbox` 同事务写入；Kafka 发送失败保留
  `RETRY_WAIT`，达到阈值标记 `FAILED`。
- Flink 按 `userId + knowledgePointId` 维护掌握度、困惑度、5 分钟提问、
  30 分钟答错、7 天正确率、推荐点击率与活跃时间。
- Flink 使用 1 小时事件去重 State、14 天画像 State TTL、5 秒输出节流和
  30 秒 Checkpoint；Redis、MySQL、画像 Topic 任一步失败都会触发重放。
- 后端消费 `profile.updated`，先读 Redis，失败回退 MySQL；同一用户和知识点
  30 秒最多触发一次，24 小时知识点冷却、7 天题目去重继续生效。
- 新推荐只从 `APPROVED + PUBLISHED` 题库选题，最多 3 条；通过
  `recommendation.updated` 推送到当前答疑上下文。
- `kaoyan.realtime-recommendation.enabled=true` 时旧监听器只写学习事实，
  不再同时生成旧推荐；关闭开关可回退原链路。

## 3. 自动化验证

| 检查 | 结果 |
| --- | --- |
| 后端 `mvn test` | 431 项通过，3 项按环境跳过 |
| Flink `mvn test` | 4 项通过 |
| 前端 `npm test` | 15 个文件、200 项通过（合并最新 `main` 后） |
| 前端 `npm run build` | 通过 |
| `git diff --check` | 通过 |
| `docker compose config --quiet` | 通过 |

新增测试覆盖：客户端事件白名单/归属校验、Outbox 消息体、Kafka 成功与失败重试、
30 秒推荐节流、重复提问/重复答错、答对掌握度、时间窗口裁剪、7 天衰减，
以及前端 20 条分批、曝光去重和失败退避。

### 运行结果（2026-12-03）

- Flyway 成功应用 `V24`，`realtime_user_profile` 与 `stream_event_outbox`
  表已创建并可读写。
- Flink 1.19.1 作业 `kaoyan-realtime-recommendation-profile` 处于 `RUNNING`，
  4/4 subtask 运行；至少 5 次 Checkpoint 成功。
- 学习事件写入后 Redis 出现：
  `masteryScore=0.0, confusionScore=0.05, questionCount5m=1,
  profileVersion=1`；MySQL 同值落库，30 天 Redis TTL 为 `2591986` 秒。
- 同一 `eventId` 重复发送后，`profileVersion`、`questionCount5m` 和困惑度均不增加。
- 连续发送两个不同 `eventId` 后得到 `confusionScore=0.2,
  questionCount5m=2, profileVersion=2`，确认不是按知识点错误地只接收第一条。
- 真实 `EXERCISE_WRONG` 事件触发后台生成 3 条推荐：
  `user_recommendation.id=72/73/74`，场景均为 `REALTIME_PROFILE`，
  对应已发布题目 `10/11/7`；`recommendation.log` 记录
  `recommendationCount=3 latencyMs=849`。
- TaskManager 停机期间新事件保留在 Kafka；恢复后作业重新进入 `RUNNING`，
  画像从 `profileVersion=3` 推进到 `profileVersion=4`，保持原有累计状态。
- 后端 `/api/v1/health/ready` 返回 MySQL、Redis、RabbitMQ 均为 `UP`。

## 4. 运行验收

启动基础设施：

```powershell
docker compose --env-file deploy/.env.example -f deploy/docker-compose.yml up -d
```

构建并提交 Flink 作业：

```powershell
Set-Location stream-jobs/realtime-recommendation
mvn clean package
docker cp target/realtime-recommendation.jar kaoyan-flink-jobmanager:/tmp/
docker exec kaoyan-flink-jobmanager flink run -d /tmp/realtime-recommendation.jar
```

运行 Kafka → Flink → Redis/MySQL smoke 验证：

```powershell
.\deploy\realtime-flink-smoke.ps1 -UserId 7 -KnowledgePointId 18 -SubjectCode MATH1
```

Flink UI：`http://localhost:8081`

## 5. 用例对应

| 用例 | 实现位置 |
| --- | --- |
| R01/R02 提问事件进入 Kafka 并 5 秒内生成画像 | `LearningEventService` → Outbox → `LearningEventJob` |
| R03 5 分钟重复提问困惑度上升 | `ProfileScoring` |
| R04/R05 答错/答对更新画像和推荐难度 | `ProfileScoring`、`RecommendationEngine.generateREALTIME` |
| R06 相同 eventId 不重复计分 | `LearningEvent` 唯一键 + Flink `event-dedupe` State |
| R07 曝光/点击更新画像 | 前端 tracker → Kafka → Flink |
| R08 30 秒推荐节流 | `RealtimeRecommendationService` Redis `setIfAbsent` |
| R09 Kafka 故障时保留事件 | `StreamEventOutboxJob` 的 `RETRY_WAIT/FAILED` |
| R10/R11 Flink 停机与 Checkpoint 恢复 | Kafka committed offsets + 30 秒 Checkpoint |
| R12 未发布内容不推荐 | `QuestionRecommendationService` 已发布候选题硬过滤 |

## 6. 已知风险

- 浏览器 `sendBeacon` 无法设置 `Authorization`。页面隐藏时实现会同时尝试
  `sendBeacon` 和带认证头的 `fetch(keepalive:true)`；后者负责实际登录态补发，
  相同 `eventId` 由后端唯一键去重。
- 开发环境 Kafka/Flink 单副本。生产部署需提高 replication factor、任务槽和资源，
  并启用外部 Checkpoint/Savepoint 存储。
- 每次画像写入会同步确认 Redis、MySQL 和 Kafka；开发规模可接受，高吞吐场景应改为
  批量 JDBC 和异步 Kafka flush，同时保持 Checkpoint 前的可确认语义。

## 7. 行为驱动改造（2026-12-05）

原先答疑侧在每条助手回答完成后请求 `scene=CHAT` 推荐，视觉上表现为“问一次生成一批题”。
现在改为：

- 答疑页面读取 `scene=REALTIME_PROFILE` 推荐池，不再针对助手消息生成即时推荐；
- 用户消息落库后立即记录 `CHAT_QUESTION_ASKED`，不依赖 DeepSeek 回答是否成功；
- 单次提问只更新画像；5 分钟内重复提问、30 分钟内出现错题或困惑度达到阈值才触发推荐；
- Flink 推荐使用 `KNOWLEDGE_POINT` 上下文，不再绑定某一条答疑消息；
- 实时推荐的知识点冷却和题目去重按 `REALTIME_PROFILE` 场景隔离，不受历史 `CHAT` 推荐阻断；
- Redis 中的时间字段在投影层归一化，避免正常画像因时区格式回退 MySQL。

本地验证：

- Flink 作业 `kaoyan-realtime-recommendation-profile` 为 `RUNNING`，4/4 task 正常；
- 重复提问后画像达到 `profileVersion=7`，生成 3 条 `REALTIME_PROFILE` 推荐；
- 新推荐 `context_type=KNOWLEDGE_POINT`，推荐理由包含掌握度、困惑度、7 天正确率和近期行为；
- 后端定向测试、前端构建和 Flink 测试均通过。

启动或重新提交作业：

```powershell
.\deploy\start-realtime.ps1
```
