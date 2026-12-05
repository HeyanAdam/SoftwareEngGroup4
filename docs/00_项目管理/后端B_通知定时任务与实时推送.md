# 后端 B：通知、定时任务与实时推送操作指南

> 适用对象：后端 B  
> 建议分支：`feat/backend-notification-jobs`  
> 角色定位：通知中心 + 定时提醒 + 周报 + WebSocket 推送  
> 公共契约：[契约_学习计划推荐通知前后端共同契约.md](./契约_学习计划推荐通知前后端共同契约.md)  
> 合作文档：[后端A_学习计划与推荐接口.md](./后端A_学习计划与推荐接口.md)

---

## 1. 你负责什么

你负责所有“由时间触发”和“通知用户”的后端能力。

必须完成：

1. 通知 REST
   - 未读数
   - 分页列表
   - 单条已读
   - 全部已读

2. 通知数据
   - `V15__notification_and_weekly_report.sql`
   - `user_notification`
   - `study_weekly_report`
   - 通知唯一键

3. 定时任务
   - 每日 08:00 今日计划提醒
   - 每 1 分钟扫描任务即将截止
   - 每 1 分钟扫描任务逾期
   - 每周日 20:00 生成周报
   - 每日 09:00 检查考试节点

4. 周报
   - 聚合任务、聊天、目标、画像数据
   - 生成 0～1 的完成率
   - 输出薄弱科目和下一步行动
   - 提供 `GET /study-reports/weekly/current`

5. WebSocket
   - 推送 `notification.created`
   - 数据库落库后再推送
   - 离线用户依靠 REST 恢复

6. 测试
   - 通知去重
   - 未读数
   - 已读权限
   - 重复扫描不重复创建
   - 周报空数据
   - WebSocket payload

---

## 2. 你不负责什么

不要做：

- 学习计划 CRUD
- 任务状态修改
- 推荐生成
- 接受/忽略推荐
- `recommendation.updated` 业务生成
- V13 表结构
- V14 权限种子
- 修改 `PermissionConstants.java`
- 修改 `RoleConstants.java`
- 修改 `RealtimeProtocol.java`
- 前端代码

不要修改：

```text
backend/src/main/resources/db/migration/V13__study_plan_task_recommendation.sql
backend/src/main/resources/db/migration/V14__seed_study_insight_permissions.sql
backend/src/main/java/com/group4/kaoyan/modules/studyplan/**
backend/src/main/java/com/group4/kaoyan/modules/recommendation/**
backend/src/main/java/com/group4/kaoyan/common/security/PermissionConstants.java
backend/src/main/java/com/group4/kaoyan/common/security/RoleConstants.java
backend/src/main/java/com/group4/kaoyan/platform/realtime/protocol/RealtimeProtocol.java
frontend/**
```

上述内容由后端 A 提供。

---

## 3. 文件所有权

### 3.1 你创建或修改

```text
backend/src/main/resources/db/migration/V15__notification_and_weekly_report.sql
backend/src/main/java/com/group4/kaoyan/modules/notification/**
backend/src/main/java/com/group4/kaoyan/modules/studyreport/**
backend/src/main/resources/mapper/notification/**
backend/src/main/resources/mapper/studyreport/**
backend/src/test/java/com/group4/kaoyan/modules/notification/**
backend/src/test/java/com/group4/kaoyan/modules/studyreport/**
```

### 3.2 你依赖但不修改

```text
V13 的 study_plan / study_task / user_recommendation
V14 的四项权限
RealtimeProtocol.TYPE_NOTIFICATION_CREATED
RealtimeDeliveryPort
SecurityUtils
R.PageData
PageQuery
```

### 3.3 跨模块读取

你的定时任务需要读取：

```text
study_task
user_study_goal
chat_message
user_profile
```

不要修改后端 A 的 Mapper 来塞入通知查询。

推荐在你的模块里建只读查询：

```text
NotificationMapper
study_task 到期/逾期查询
user_study_goal 考试节点查询
chat_message 周报统计查询
```

或者创建：

```text
ReminderSourceMapper
WeeklyReportMetricsMapper
```

这些 Mapper 归你维护。

---

## 4. 本次接口

你负责：

```text
GET /api/v1/notifications/unread-count
GET /api/v1/notifications
PUT /api/v1/notifications/{id}/read
PUT /api/v1/notifications/read-all
GET /api/v1/study-reports/weekly/current
```

不属于你：

```text
GET   /api/v1/study-plans/today
POST  /api/v1/study-plans/today/generate
PATCH /api/v1/study-tasks/{id}
GET   /api/v1/recommendations
POST  /api/v1/recommendations/{id}/accept
POST  /api/v1/recommendations/{id}/dismiss
```

---

## 5. 并行开发与依赖

你依赖后端 A 的基础 PR：

```text
feat/backend-study-foundation
```

它必须已经提供 V13/V14、权限常量和实时事件常量。

推荐工作顺序：

```text
1. 先读契约和现有 Job 写法
2. 先写通知/周报 DTO、Service 逻辑和单元测试
3. 后端 A 的基础 PR 合并 main 后，再从 main 创建自己的分支
4. 后端 A 的功能 PR 合并后，再执行一次 rebase
5. 再跑 Flyway、联调和 WebSocket
```

如果 A 的 V13 尚未合并：

- 可以先写 V15 DDL。
- 可以写纯 Service 测试。
- 不要为了本地启动而复制一份 V13。
- 不要把 V15 改成 V13。
- 不要直接改 A 的分支或文件。

后端 A 基础 PR 已合并时：

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
```

---

## 6. 开始前阅读

按顺序阅读：

1. 公共契约。
2. 后端 A 的操作指南。
3. `OutboxPublisherJob.java`
4. `AsyncTaskRecoveryJob.java`
5. `UploadCleanupJob.java`
6. `RealtimeDeliveryPort.java`
7. `RealtimeProtocol.java`
8. `R.java`
9. `PageQuery.java`
10. `SecurityUtils.java`
11. `DashboardStatisticsService.java`

重点理解：

- 定时任务已有统一 `@EnableScheduling`。
- 正式 Job 使用 `@Profile("!test")`。
- 失败任务要捕获顶层异常。
- 分页使用 `R.PageData`。
- WebSocket 推送只通过 `RealtimeDeliveryPort`。

---

## 7. GitHub 操作

### 7.1 开始条件

先确认后端 A 的基础 PR 已经合并：

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git ls-files backend/src/main/resources/db/migration/V13__study_plan_task_recommendation.sql
git ls-files backend/src/main/resources/db/migration/V14__seed_study_insight_permissions.sql
```

同时确认：

```text
PermissionConstants.NOTIFICATION_VIEW
RealtimeProtocol.TYPE_NOTIFICATION_CREATED
```

这些内容在 `main` 中都存在后，才能创建自己的功能分支。

### 7.2 创建功能分支

```powershell
git status
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c feat/backend-notification-jobs
git push -u origin feat/backend-notification-jobs
```

### 7.3 与后端 A 的合并顺序

推荐：

1. A 的基础 PR 合并到 `main`。
2. 你从最新 `main` 创建功能分支。
3. 你和后端 A 并行开发。
4. A 的功能 PR 合并后，你 rebase 最新 `main`。
5. 继续通知/周报/Job 最终联调并创建 PR。

不要把自己的 PR base 设成 A 的功能分支。

### 7.4 同步 main

```powershell
git fetch origin
git switch feat/backend-notification-jobs
git rebase origin/main
```

冲突：

1. 查看 `git status`。
2. 共享类冲突联系后端 A。
3. 不要自己重写 A 的 V13。
4. `mvn test`。
5. `git add`。
6. `git rebase --continue`。

无法处理：

```powershell
git rebase --abort
```

### 7.5 创建 PR

```powershell
gh pr create --base main --head feat/backend-notification-jobs --title "feat(backend): 通知、定时任务与周报"
```

---

## 8. 本地开发

先保证 A 的迁移在 main 或本地工作区存在。

```powershell
cd deploy
docker compose up -d mysql redis rabbitmq

cd ../backend
mvn spring-boot:run
```

检查：

```text
http://localhost:8080/api/v1/health/ready
http://localhost:8080/swagger-ui/index.html
```

测试：

```powershell
cd backend
mvn test
```

---

## 9. 数据库迁移 V15

创建：

```text
backend/src/main/resources/db/migration/V15__notification_and_weekly_report.sql
```

不要修改 V13、V14 或更早迁移。

### 9.1 user_notification

```sql
CREATE TABLE IF NOT EXISTS user_notification (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  type VARCHAR(32) NOT NULL,
  severity VARCHAR(20) NOT NULL DEFAULT 'INFO',
  title VARCHAR(200) NOT NULL,
  content VARCHAR(2000) NOT NULL,
  action_path VARCHAR(500) NULL,
  is_read TINYINT NOT NULL DEFAULT 0,
  read_at DATETIME NULL,
  dedup_key VARCHAR(191) NOT NULL,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  UNIQUE KEY uk_notification_dedup (dedup_key),
  KEY idx_notification_user_read_time (user_id, is_read, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户站内通知';
```

### 9.2 study_weekly_report

```sql
CREATE TABLE IF NOT EXISTS study_weekly_report (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  week_start DATE NOT NULL,
  week_end DATE NOT NULL,
  completion_rate DECIMAL(6,4) NOT NULL DEFAULT 0,
  study_minutes INT NOT NULL DEFAULT 0,
  chat_questions INT NOT NULL DEFAULT 0,
  weak_subjects_json JSON NULL,
  next_actions_json JSON NULL,
  summary VARCHAR(2000) NOT NULL DEFAULT '',
  generated_at DATETIME NULL,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  UNIQUE KEY uk_report_user_week (user_id, week_start)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='每周学习诊断';
```

### 9.3 必查索引

- 通知按 user_id + is_read + create_time 查询。
- 周报按 user_id + week_start 唯一。
- 通知 dedup_key 唯一。

---

## 10. DTO 与实体

### 10.1 UserNotification

字段：

```text
id
userId
type
severity
title
content
actionPath
read
readAt
dedupKey
createTime
updateTime
```

数据库列：

```text
is_read
```

实体属性可用 `read`，XML 显式映射：

```xml
<result column="is_read" property="read"/>
```

### 10.2 NotificationVO

不要把 `userId/dedupKey` 返回给前端。

前端字段：

```ts
id
type
severity
title
content
actionPath
read
createdAt
readAt
```

### 10.3 WeeklyStudyReportSummaryVO

字段：

```text
reportId
weekStart
weekEnd
completionRate
studyMinutes
chatQuestions
weakSubjects
summary
nextActions
generatedAt
```

---

## 11. 通知 REST

### 11.1 未读数

```java
@SaCheckPermission(PermissionConstants.NOTIFICATION_VIEW)
@GetMapping("/api/v1/notifications/unread-count")
public R<UnreadCountVO> unreadCount()
```

SQL：

```sql
SELECT COUNT(*)
FROM user_notification
WHERE user_id = #{userId}
  AND is_read = 0
```

返回：

```json
{
  "unreadCount": 3
}
```

### 11.2 列表

```java
@SaCheckPermission(PermissionConstants.NOTIFICATION_VIEW)
@GetMapping("/api/v1/notifications")
public R<R.PageData<NotificationVO>> list(
        @RequestParam(defaultValue = "ALL") String status,
        @RequestParam(name = "page_num", defaultValue = "1") long pageNum,
        @RequestParam(name = "page_size", defaultValue = "20") long pageSize)
```

状态：

```text
UNREAD
ALL
```

分页：

```java
PageQuery page = PageQuery.of(pageNum, pageSize);
```

SQL：

```sql
SELECT ...
FROM user_notification
WHERE user_id = #{userId}
  AND (#{unreadOnly} = 0 OR is_read = 0)
ORDER BY create_time DESC, id DESC
LIMIT #{offset}, #{size}
```

响应必须是：

```json
{
  "list": [],
  "total": 0,
  "page_num": 1,
  "page_size": 20
}
```

不要写 `items/pageNum/pageSize`。

### 11.3 单条已读

```java
@SaCheckPermission(PermissionConstants.NOTIFICATION_UPDATE)
@PutMapping("/api/v1/notifications/{id}/read")
```

流程：

```text
按 id 查询
  → 不存在 404
  → user_id 不是当前用户 10009
  → UPDATE is_read=1, read_at=now
  → 查询最新未读数
  → 返回 id/read/unreadCount
```

不要使用 `DataScopeService.requireSelf()`。

### 11.4 全部已读

```sql
UPDATE user_notification
SET is_read = 1,
    read_at = #{now},
    update_time = #{now}
WHERE user_id = #{userId}
  AND is_read = 0
```

返回：

```json
{
  "updated": 3,
  "unreadCount": 0
}
```

---

## 12. 通知创建服务

创建统一入口：

```text
NotificationService.createIfAbsent(command)
```

Command：

```java
public record CreateNotificationCommand(
        Long userId,
        String type,
        String severity,
        String title,
        String content,
        String actionPath,
        String dedupKey
) {
}
```

Result：

```java
public record CreateNotificationResult(
        boolean created,
        NotificationVO notification,
        long unreadCount
) {
}
```

要求：

- 标题最多 200。
- 正文最多 2000。
- `actionPath` 必须为空或以 `/` 开头。
- 拒绝 `//host` 和外站 URL。
- `content` 是纯文本。
- 不保存完整聊天正文。

SQL 防重：

```sql
INSERT INTO user_notification (...)
VALUES (...)
ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id)
```

然后重新查询并按 `dedup_key` 判断是否首次。

---

## 13. 通知推送

创建 `NotificationPushService`。

### 13.1 时机

```text
createIfAbsent 事务提交
  → created = true
  → RealtimeDeliveryPort.pushToUser
```

如果 `created = false`，不重复推送。

### 13.2 事件

使用 A 提供的常量：

```java
RealtimeProtocol.TYPE_NOTIFICATION_CREATED
```

Payload：

```json
{
  "eventId": "uuid",
  "notification": {},
  "unreadCount": 3
}
```

`notification` 必须复用 REST VO 转换器。

### 13.3 失败

- 推送返回 0：用户离线，正常。
- 抛异常：记录 WARN。
- 不回滚数据库通知。
- 不把推送失败返回给定时任务调用方。

---

## 14. Job 公共要求

每个 Job：

```java
@Component
@Profile("!test")
@RequiredArgsConstructor
```

方法：

```java
@Scheduled(...)
public void run() {
    try {
        service.execute();
    } catch (Exception e) {
        log.error("任务失败", e);
    }
}
```

要求：

- 单个用户失败不中断整批。
- 使用 `Clock` 和 `Asia/Shanghai`。
- 通知必须幂等。
- 不创建每用户 Timer。
- 配置项提供默认间隔，便于测试。

---

## 15. 每日计划提醒

```java
@Scheduled(cron = "0 0 8 * * *", zone = "Asia/Shanghai")
```

查询今天：

- 有学习计划
- 有未完成任务

标题：

```text
今日学习计划
```

正文示例：

```text
今天还有 3 项任务，预计需要 65 分钟。
```

去重键：

```text
DAILY_PLAN:{userId}:{planDate}
```

---

## 16. 截止提醒

```java
@Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
```

查询：

```sql
WHERE status IN ('TODO', 'IN_PROGRESS')
  AND deleted = 0
  AND due_at > #{now}
  AND due_at <= DATE_ADD(#{now}, INTERVAL 30 MINUTE)
```

去重键：

```text
TASK_DUE:{taskId}:{dueAtEpochSecond}
```

修改任务截止时间后，`dueAtEpochSecond` 改变，可以产生新提醒。

---

## 17. 逾期提醒

```java
@Scheduled(fixedDelay = 60_000, initialDelay = 45_000)
```

查询：

```sql
WHERE status IN ('TODO', 'IN_PROGRESS')
  AND deleted = 0
  AND due_at < #{now}
```

去重键：

```text
TASK_OVERDUE:{taskId}:{dueAtEpochSecond}
```

即使每分钟都查到同一任务，也只能创建一条。

---

## 18. 考试节点提醒

```java
@Scheduled(cron = "0 0 9 * * *", zone = "Asia/Shanghai")
```

有效目标：

```text
user_study_goal.status = 1
user_study_goal.deleted = 0
exam_date 不为空
```

节点：

```text
30 天
14 天
7 天
1 天
```

去重键：

```text
EXAM:{userId}:{examDate}:{milestoneDays}
```

---

## 19. 周报生成

### 19.1 周期

```java
LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
LocalDate weekEnd = weekStart.plusDays(6);
```

### 19.2 统计

#### completionRate

```text
本周 COMPLETED 任务 / 本周非 CANCELLED 总任务
```

没有任务时为 0。

#### studyMinutes

本周已完成任务的 `estimated_minutes` 之和。

#### chatQuestions

本周 `chat_message.role = 'user'` 的数量。

#### weakSubjects

第一版：

- 周报中未完成率最高的科目
- 有逾期任务的科目
- 用户画像薄弱点

最多 3 项并去重。

#### nextActions

规则：

1. 有逾期任务，先补逾期。
2. 完成率低于 0.6，下周减少任务量。
3. 完成率高于 0.8，逐步增加专项任务。

最多 3 项。

### 19.3 生成实现

不要为了本周时间强行调用 LLM。

先实现：

```java
RuleBasedWeeklyReportGenerator
```

接口：

```java
public interface WeeklyReportGenerator {
    WeeklyReportContent generate(WeeklyMetrics metrics);
}
```

后续可以换成 LLM 实现。

### 19.4 持久化

`user_id + week_start` 唯一。

重复运行：

```text
有报告：更新本次汇总
无报告：插入
```

### 19.5 接口

```java
@SaCheckPermission(PermissionConstants.STUDY_PLAN_VIEW)
@GetMapping("/api/v1/study-reports/weekly/current")
```

未生成返回：

```text
reportId = null
summary = ""
nextActions = []
```

不要返回 404。

---

## 20. 周报定时任务

```java
@Scheduled(cron = "0 0 20 * * SUN", zone = "Asia/Shanghai")
```

流程：

```text
遍历有关注数据的用户
  → 计算本周指标
  → upsert 周报
  → 创建 WEEKLY_REPORT 通知
  → 推送 notification.created
```

去重键：

```text
WEEKLY_REPORT:{userId}:{weekStart}
```

如果周报只是更新、不创建新通知，不要重复推送。

---

## 21. 测试

### 21.1 NotificationServiceTest

- 第一次 createIfAbsent 返回 created=true
- 相同 dedupKey 第二次返回 false
- 列表只返回本人
- 单条已读返回最新未读数
- 全部已读返回 0
- 他人通知返回 10009
- 非法 actionPath 拒绝

### 21.2 NotificationApiContractTest

验证：

```text
$.data.unreadCount
$.data.list
$.data.total
$.data.page_num
$.data.page_size
```

并反射检查：

```text
@SaCheckPermission
```

### 21.3 ReminderJobTest

- 同一任务扫描两次只创建一条
- 已完成任务不提醒
- 已取消任务不提醒
- 修改截止时间后生成新通知
- 用户离线不影响落库

### 21.4 WeeklyReportServiceTest

- 没有任务时 completionRate=0
- 完成率计算正确
- 统计分钟数
- 统计提问数
- 空周报接口结构
- 同周重复生成不重复行

### 21.5 NotificationPushServiceTest

- 只推 `notification.created`
- payload 使用 REST VO
- 推送异常不回滚
- created=false 不重复推送

运行：

```powershell
cd backend
mvn test
mvn -DskipTests package
```

---

## 22. 手工验证

1. 使用学生账号登录。
2. 查未读数。
3. 查通知列表。
4. 将任务截止时间设置为 29 分钟后。
5. 等待一遍扫描。
6. 查通知，出现 `TASK_DUE`。
7. 再等待一遍扫描。
8. 通知数量不变。
9. 标记已读。
10. 未读数减少。
11. 全部已读。
12. 未读数为 0。
13. 将任务截止时间改到过去。
14. 扫描后出现 `TASK_OVERDUE`。
15. 打开 WebSocket。
16. 手工创建下一条到期任务。
17. 收到 `notification.created`。
18. 断开 WebSocket 后再触发一条。
19. 页面不实时更新，但刷新 REST 仍能查到。

---

## 23. 提交与 PR

建议提交：

```text
feat(backend): 增加通知与周报数据库结构
feat(backend): 实现通知列表与已读接口
feat(backend): 增加任务截止与逾期提醒
feat(backend): 增加周报聚合与考试节点提醒
feat(backend): 推送通知实时事件
test(backend): 补充通知去重与定时任务测试
```

只添加自己的文件：

```powershell
git add backend/src/main/java/com/group4/kaoyan/modules/notification
git add backend/src/main/java/com/group4/kaoyan/modules/studyreport
git add backend/src/main/resources/mapper/notification
git add backend/src/main/resources/mapper/studyreport
git add backend/src/main/resources/db/migration/V15__notification_and_weekly_report.sql
git add backend/src/test/java/com/group4/kaoyan/modules/notification
git add backend/src/test/java/com/group4/kaoyan/modules/studyreport
```

不要 `git add .`。

PR 模板：

```markdown
## 本次修改

- 通知表和周报表
- 通知未读数/列表/已读
- 每日计划、截止、逾期、考试节点 Job
- 周报聚合接口
- notification.created 推送

## 范围

- [x] 只修改后端 B 所属文件
- [ ] 未修改学习计划和推荐
- [ ] 未修改 V13/V14
- [ ] 未修改 frontend

## 验证

- [ ] mvn test
- [ ] Flyway V13/V14/V15
- [ ] 重复扫描不重复创建
- [ ] 未读数正确
- [ ] 他人通知 10009
- [ ] WebSocket 推送正常

## 依赖

- 后端 A 的 study_task 表
- A 提供 notification:* 权限
- A 提供 TYPE_NOTIFICATION_CREATED
```

---

## 24. 完成标准

- [ ] V15 执行成功
- [ ] 通知 dedup_key 唯一
- [ ] 周报 user+week 唯一
- [ ] 未读数接口正确
- [ ] 列表使用 `list/page_num/page_size`
- [ ] 单条已读/全部已读正确
- [ ] 只允许访问本人通知
- [ ] 每日计划提醒幂等
- [ ] 截止提醒幂等
- [ ] 逾期提醒幂等
- [ ] 考试节点提醒幂等
- [ ] 周报可生成、可重复更新
- [ ] 周报未生成时返回空结构
- [ ] 通知先落库后推送
- [ ] `notification.created` payload 正确
- [ ] `mvn test` 通过
- [ ] `mvn -DskipTests package` 通过
- [ ] PR 已邀请后端 A 和前端 B Review

---

## 25. 第一条执行消息

> 你负责后端 B。先等后端 A 的 `feat/backend-study-foundation` 合并到最新 `main`，再从 `main` 创建 `feat/backend-notification-jobs`。实现 V15、通知、周报、定时任务和 notification.created 推送，不要修改 A 的 V13/V14、权限常量或推荐业务。A 的功能 PR 合并后 rebase 最新 main，再做完整 Flyway 和接口验证。通知必须先落库再推送，所有提醒用 dedup_key 防重，分页使用现有 R.PageData。完成后运行 mvn test 和打包再提 PR。
