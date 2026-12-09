# 后端 A：学习计划与推荐接口操作指南

> 适用对象：后端 A  
> 基础 PR 分支：`feat/backend-study-foundation`  
> 功能 PR 分支：`feat/backend-study-core`  
> 角色定位：数据库/权限基础 + 学习计划任务 + 推荐接口  
> 公共契约：[契约_学习计划推荐通知前后端共同契约.md](./契约_学习计划推荐通知前后端共同契约.md)  
> 合作文档：[后端B_通知定时任务与实时推送.md](./后端B_通知定时任务与实时推送.md)

---

## 1. 你负责什么

你负责本次功能的数据基础、权限基础、学习计划和推荐主干。

必须完成：

1. 数据库迁移
   - `V13__study_plan_task_recommendation.sql`
   - `V14__seed_study_insight_permissions.sql`

2. RBAC
   - `recommendation:view`
   - `recommendation:update`
   - `notification:view`
   - `notification:update`
   - `STUDENT` 默认授权

3. 学习计划与任务
   - 获取今日计划
   - 生成今日计划
   - 修改任务状态
   - 乐观锁
   - 逾期计算

4. 推荐
   - 查询推荐
   - 规则式推荐生成
   - 接受推荐
   - 忽略推荐
   - 接受幂等
   - 推荐去重

5. 推荐实时推送
   - 任务完成后推送 `recommendation.updated`
   - 在 `RealtimeProtocol` 中定义推荐和通知两种事件常量，供后端 B 复用

6. 后端测试
   - 任务状态机
   - 版本冲突
   - 推荐去重
   - 接受幂等
   - Controller JSON 契约

---

## 2. 你不负责什么

不要做：

- 通知列表和已读接口
- 通知中心业务
- 每日 08:00 提醒
- 任务截止/逾期提醒 Job
- 周报 Job
- 考试节点 Job
- 周报聚合
- 通知 WebSocket 发送
- 前端页面

不要修改：

```text
backend/src/main/java/com/group4/kaoyan/modules/notification/**
backend/src/main/java/com/group4/kaoyan/modules/studyreport/**
backend/src/main/resources/db/migration/V15__notification_and_weekly_report.sql
frontend/**
```

通知和调度相关文件属于后端 B。

---

## 3. 文件所有权

### 3.1 你创建或修改

```text
backend/src/main/resources/db/migration/V13__study_plan_task_recommendation.sql
backend/src/main/resources/db/migration/V14__seed_study_insight_permissions.sql
backend/src/main/java/com/group4/kaoyan/common/security/PermissionConstants.java
backend/src/main/java/com/group4/kaoyan/common/security/RoleConstants.java
backend/src/main/java/com/group4/kaoyan/platform/realtime/protocol/RealtimeProtocol.java
backend/src/main/java/com/group4/kaoyan/modules/studyplan/**
backend/src/main/java/com/group4/kaoyan/modules/recommendation/**
backend/src/main/resources/mapper/studyplan/**
backend/src/main/resources/mapper/recommendation/**
backend/src/test/java/com/group4/kaoyan/modules/studyplan/**
backend/src/test/java/com/group4/kaoyan/modules/recommendation/**
```

### 3.2 后端 B 创建或修改

```text
backend/src/main/resources/db/migration/V15__notification_and_weekly_report.sql
backend/src/main/java/com/group4/kaoyan/modules/notification/**
backend/src/main/java/com/group4/kaoyan/modules/studyreport/**
backend/src/main/resources/mapper/notification/**
backend/src/main/resources/mapper/studyreport/**
backend/src/test/java/com/group4/kaoyan/modules/notification/**
backend/src/test/java/com/group4/kaoyan/modules/studyreport/**
```

### 3.3 共享基础文件

由你统一维护：

```text
PermissionConstants.java
RoleConstants.java
RealtimeProtocol.java
```

你必须尽早完成并推送，否则后端 B 无法稳定引用权限和消息类型常量。

---

## 4. 本次接口

你负责：

```text
GET   /api/v1/study-plans/today
POST  /api/v1/study-plans/today/generate
PATCH /api/v1/study-tasks/{id}
GET   /api/v1/recommendations
POST  /api/v1/recommendations/{id}/accept
POST  /api/v1/recommendations/{id}/dismiss
```

不属于你：

```text
GET   /api/v1/notifications/unread-count
GET   /api/v1/notifications
PUT   /api/v1/notifications/{id}/read
PUT   /api/v1/notifications/read-all
GET   /api/v1/study-reports/weekly/current
```

---

## 5. 开始前阅读

按顺序阅读：

1. 公共契约。
2. `R.java`
3. `BizException.java`
4. `ErrorCode.java`
5. `SecurityUtils.java`
6. `DataScopeService.java`
7. `PageQuery.java`
8. `UserProfileService.java`
9. `UserStudyGoalMapper.xml`
10. `IdempotencyInterceptor.java`
11. `RealtimeDeliveryPort.java`
12. `RealtimeProtocol.java`

必须理解：

- 成功统一返回 `R<T>`。
- 业务异常使用 `BizException`。
- 当前用户使用 `SecurityUtils.currentUserId()`。
- `DataScopeService.requireSelf()` 会放行 `ALL` 数据范围，不适合学生私有通知。
- `@Idempotent` 要求 `Idempotency-Key`。
- `RealtimeDeliveryPort` 是 WebSocket 唯一业务出口。

---

## 6. GitHub 操作

### 6.1 PR 1：创建基础分支

```powershell
git status
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c feat/backend-study-foundation
git push -u origin feat/backend-study-foundation
```

### 6.2 完成基础 PR

尽早完成：

```text
V13
V14 权限种子
PermissionConstants
RoleConstants
RealtimeProtocol 两个事件常量
基础实体
```

提交：

```powershell
git add backend/src/main/resources/db/migration/V13__study_plan_task_recommendation.sql
git add backend/src/main/resources/db/migration/V14__seed_study_insight_permissions.sql
git add backend/src/main/java/com/group4/kaoyan/common/security/PermissionConstants.java
git add backend/src/main/java/com/group4/kaoyan/common/security/RoleConstants.java
git add backend/src/main/java/com/group4/kaoyan/platform/realtime/protocol/RealtimeProtocol.java
git commit -m "feat(backend): 增加学习计划与推荐基础结构"
git push
```

创建基础 PR：

```powershell
gh pr create --base main --head feat/backend-study-foundation --title "feat(backend): 学习计划与推荐基础"
```

基础 PR 至少运行：

```powershell
mvn test
```

基础 PR 合并后，在群里通知后端 B：

> `feat/backend-study-foundation` 已合并，V13、V14、权限和实时事件常量已经在最新 main。请更新 main 后再拉 `feat/backend-notification-jobs`。

### 6.3 PR 2：从基础版 main 创建功能分支

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c feat/backend-study-core
git push -u origin feat/backend-study-core
```

现在才实现完整计划、任务和推荐业务。

### 6.4 同步 main

```powershell
git fetch origin
git switch feat/backend-study-core
git rebase origin/main
```

冲突处理：

1. 查看 `git status`。
2. 共享文件优先与后端 B 确认。
3. `mvn test`。
4. `git add`。
5. `git rebase --continue`。

无法处理：

```powershell
git rebase --abort
```

### 6.5 创建功能 PR

```powershell
gh pr create --base main --head feat/backend-study-core --title "feat(backend): 学习计划与推荐接口"
```

这个功能 PR 可以提前创建为 Draft，但最终合并要等后端 B 和自己的待办都通过验收。

---

## 7. 数据库迁移 V13

创建：

```text
backend/src/main/resources/db/migration/V13__study_plan_task_recommendation.sql
```

不要修改 V1～V12。

### 7.1 study_plan

```sql
CREATE TABLE IF NOT EXISTS study_plan (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  plan_date DATE NOT NULL,
  title VARCHAR(200) NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  version INT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  UNIQUE KEY uk_plan_user_date (user_id, plan_date),
  KEY idx_plan_user_status (user_id, status, plan_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='每日学习计划';
```

### 7.2 study_task

```sql
CREATE TABLE IF NOT EXISTS study_task (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  plan_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  plan_date DATE NOT NULL,
  title VARCHAR(200) NOT NULL,
  subject VARCHAR(64) NOT NULL,
  knowledge_point VARCHAR(200) NULL,
  estimated_minutes INT NOT NULL DEFAULT 0,
  due_at DATETIME NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'TODO',
  priority INT NOT NULL DEFAULT 50,
  version INT NOT NULL DEFAULT 0,
  completed_at DATETIME NULL,
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  KEY idx_task_user_date (user_id, plan_date, deleted),
  KEY idx_task_due (user_id, status, due_at, deleted),
  KEY idx_task_plan (plan_id, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学习任务';
```

任务状态只存：

```text
TODO
IN_PROGRESS
COMPLETED
CANCELLED
```

不存 `OVERDUE`。

### 7.3 user_recommendation

```sql
CREATE TABLE IF NOT EXISTS user_recommendation (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  scene VARCHAR(32) NOT NULL,
  context_type VARCHAR(32) NOT NULL,
  context_id BIGINT NULL,
  type VARCHAR(32) NOT NULL,
  title VARCHAR(200) NOT NULL,
  reason VARCHAR(500) NOT NULL,
  action_type VARCHAR(32) NOT NULL,
  action_label VARCHAR(64) NOT NULL,
  action_path VARCHAR(500) NULL,
  score DECIMAL(6,4) NOT NULL DEFAULT 0,
  estimated_minutes INT NULL,
  subject VARCHAR(64) NULL,
  knowledge_point VARCHAR(200) NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  accepted_task_id BIGINT NULL,
  dedup_key VARCHAR(191) NOT NULL,
  expires_at DATETIME NULL,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  UNIQUE KEY uk_recommendation_dedup (dedup_key),
  KEY idx_recommendation_user_scene (user_id, scene, status, expires_at),
  KEY idx_recommendation_context (user_id, context_type, context_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户推荐';
```

推荐去重键示例：

```text
TODAY:{userId}:{planDate}
CHAT:{userId}:{messageId}
TASK_COMPLETE:{userId}:{taskId}
```

如果同一上下文需要多条，可把推荐类型和知识点加入键：

```text
CHAT:{userId}:{messageId}:{type}:{knowledgePoint}
```

---

## 8. 权限迁移 V14

创建：

```text
backend/src/main/resources/db/migration/V14__seed_study_insight_permissions.sql
```

先插入权限字典，再绑定学生角色。

```sql
INSERT INTO sys_permission
  (perm_code, perm_name, perm_type, parent_id, path, sort)
VALUES
  ('recommendation:view', '查看导学推荐', 'API', 0, NULL, 45),
  ('recommendation:update', '接受或忽略推荐', 'API', 0, NULL, 46),
  ('notification:view', '查看通知', 'API', 0, NULL, 47),
  ('notification:update', '更新通知状态', 'API', 0, NULL, 48)
AS seed
ON DUPLICATE KEY UPDATE
  perm_name = seed.perm_name,
  perm_type = seed.perm_type,
  parent_id = seed.parent_id,
  path = seed.path,
  sort = seed.sort;

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p
  ON p.perm_code IN (
    'recommendation:view',
    'recommendation:update',
    'notification:view',
    'notification:update'
  )
WHERE r.role_code = 'STUDENT';
```

### 8.1 PermissionConstants

新增：

```java
public static final String RECOMMENDATION_VIEW = "recommendation:view";
public static final String RECOMMENDATION_UPDATE = "recommendation:update";
public static final String NOTIFICATION_VIEW = "notification:view";
public static final String NOTIFICATION_UPDATE = "notification:update";
```

加入 `CATALOG`。

### 8.2 RoleConstants

在 `STUDENT.defaultPermissions` 中加入上述四条。

### 8.3 RealtimeProtocol

新增：

```java
public static final String TYPE_RECOMMENDATION_UPDATED = "recommendation.updated";
public static final String TYPE_NOTIFICATION_CREATED = "notification.created";
```

即使通知推送由后端 B 实现，常数也由你统一加入，避免两边都修改同一文件。

### 8.4 文档同步

修改：

```text
docs/00_项目管理/角色权限矩阵.md
docs/00_项目管理/权限码清单.csv
```

---

## 9. 包结构

```text
modules/studyplan/
├── controller/StudyPlanController.java
├── dto/
├── entity/
├── mapper/
├── service/
└── __tests__ equivalent under backend/src/test

modules/recommendation/
├── controller/RecommendationController.java
├── dto/
├── entity/UserRecommendation.java
├── mapper/RecommendationMapper.java
└── service/
```

Mapper 必须加 `@Mapper`。

XML：

```text
backend/src/main/resources/mapper/studyplan/StudyPlanMapper.xml
backend/src/main/resources/mapper/studyplan/StudyTaskMapper.xml
backend/src/main/resources/mapper/recommendation/RecommendationMapper.xml
```

---

## 10. 今日学习计划

Controller：

```java
@SaCheckPermission(PermissionConstants.STUDY_PLAN_VIEW)
@GetMapping("/api/v1/study-plans/today")
public R<StudyPlanVO> today() {
    return R.ok(studyPlanService.today(SecurityUtils.currentUserId()));
}
```

流程：

```text
currentUserId
  → 查询有效备考目标
  → 查询今日 plan
  → 查询 task
  → 计算 overdue
  → 计算 summary
  → 返回 VO
```

### 10.1 日期

配置一个 `Clock`：

```java
Clock.system(ZoneId.of("Asia/Shanghai"))
```

测试使用固定 Clock。

### 10.2 空计划

没有 plan 时返回：

```json
{
  "planId": 0,
  "planDate": "2026-11-26",
  "title": "",
  "examDate": null,
  "daysUntilExam": null,
  "summary": {
    "completedTasks": 0,
    "totalTasks": 0,
    "studyMinutes": 0,
    "streakDays": 0
  },
  "tasks": []
}
```

不要返回 404。

### 10.3 逾期

```java
boolean overdue =
    !"COMPLETED".equals(task.getStatus())
    && !"CANCELLED".equals(task.getStatus())
    && task.getDueAt() != null
    && task.getDueAt().isBefore(now);
```

---

## 11. 生成今日计划

Controller：

```java
@SaCheckPermission(PermissionConstants.STUDY_PLAN_CREATE)
@PostMapping("/api/v1/study-plans/today/generate")
```

请求体为空对象。

流程图：

```text
@Transactional
用户今天已有计划
  → 直接返回已有计划

没有计划
  → 查询有效 user_study_goal
  → 没有目标：400 + 10000
  → 创建 plan
  → 创建 1～3 个 task
  → 返回完整计划
```

生成规则：

- 科目来自目标单科分。
- 总时长参考 `user_profile.weekly_study_minutes`。
- 每项 15～40 分钟。
- 有 `weak_points_json` 时优先使用。
- 没有时使用“基础知识点复习”。

唯一性：

```text
(user_id, plan_date)
```

并发重复提交时靠唯一键兜底，捕获 `DuplicateKeyException` 后重新查询今日计划并返回。

---

## 12. 修改任务状态

Controller：

```java
@SaCheckPermission(PermissionConstants.STUDY_TASK_UPDATE)
@PatchMapping("/api/v1/study-tasks/{id}")
```

请求：

```java
public record StudyTaskUpdateRequest(
    String status,
    Integer expectedVersion
) {
}
```

校验：

- 状态只能是 `TODO/IN_PROGRESS/COMPLETED`
- `expectedVersion >= 0`

流程：

```text
查询任务
  → null：404
  → user_id 不是当前用户：10009
  → 校验状态
  → 条件 UPDATE
```

SQL：

```sql
UPDATE study_task
SET status = #{status},
    completed_at = CASE
      WHEN #{status} = 'COMPLETED' THEN #{now}
      ELSE NULL
    END,
    version = version + 1,
    update_time = #{now}
WHERE id = #{id}
  AND user_id = #{userId}
  AND version = #{expectedVersion}
  AND deleted = 0
```

影响 0 行时：

```text
重新查询
  → 不存在 404
  → 不是本人 10009
  → 存在但版本变化 409
```

成功后返回更新的任务 VO。

### 12.1 任务完成后的推荐

在事务提交后：

```text
生成 TASK_COMPLETE 推荐
  → 保存/刷新推荐记录
  → RealtimeDeliveryPort 推送 recommendation.updated
```

不要在数据库事务未提交时推送。

建议使用 `TransactionSynchronization.afterCommit()`。

推送失败：

- 只记录 WARN
- 不影响任务更新

---

## 13. 推荐查询

Controller：

```java
@SaCheckPermission(PermissionConstants.RECOMMENDATION_VIEW)
@GetMapping("/api/v1/recommendations")
```

参数：

```java
String scene,
String contextType,
Long contextId,
Integer limit
```

校验：

- 三个 scene 枚举
- limit 默认 3，最大 10
- context 必须属于当前用户

### 13.1 首次生成

推荐接口可以采用按需生成：

```text
查询 ACTIVE 推荐
  → 有：返回
  → 无：调用 RecommendationEngine 生成
  → 保存
  → 返回
```

GET 不修改业务核心状态，只物化推荐缓存，可以接受。

### 13.2 推荐引擎

第一版规则：

#### TODAY

优先：

1. 已逾期未完成任务
2. 高优先级 TODO
3. 薄弱知识点
4. 即将截止任务

#### CHAT

1. 根据 messageId 查询助手消息及用户问题。
2. 确认消息属于当前用户。
3. 从问题中匹配科目关键词。
4. 找同科目未完成任务。
5. 没有任务时推荐知识点复习。

#### TASK_COMPLETE

1. 同计划下一个未完成任务。
2. 同为薄弱点或同科任务。
3. 最近聊天中的相关知识点。

不要每次调用 LLM。规则失败返回空数组。

---

## 14. 接受推荐

Controller：

```java
@Idempotent
@SaCheckPermission(PermissionConstants.RECOMMENDATION_UPDATE)
@PostMapping("/api/v1/recommendations/{id}/accept")
```

前端必须携带：

```text
Idempotency-Key
```

Service 事务：

```text
按 id 查询推荐
  → null：404
  → 不是本人：10009
  → DISMISSED/EXPIRED：409
  → ACCEPTED 且 accepted_task_id 非空：返回原任务
  → action_type 非 CREATE_TASK：409
  → 创建 task
  → 更新推荐 ACCEPTED + accepted_task_id
  → 返回 recommendation + task
```

`@Idempotent` 负责同一 Key 的 HTTP 响应回放。

Service 的 accepted_task_id 负责“不同 Key 重复接受同一推荐”仍不重复创建任务。

---

## 15. 忽略推荐

```text
@Transactional
查询推荐
  → 不存在 404
  → 不是本人 10009
  → UPDATE status=DISMISSED
  → 返回 id + status
```

已忽略重复调用仍返回成功。

---

## 16. 推荐 WebSocket

事件类型来自你维护的：

```java
RealtimeProtocol.TYPE_RECOMMENDATION_UPDATED
```

Payload：

```json
{
  "eventId": "uuid",
  "scene": "TASK_COMPLETE",
  "contextType": "TASK",
  "contextId": 501,
  "items": []
}
```

使用：

```java
delivery.pushToUser(userId, new RealtimeOutboundMessage(
    RealtimeProtocol.TYPE_RECOMMENDATION_UPDATED,
    "push-rec-" + eventId,
    null,
    null,
    nowText,
    payload
));
```

不要直接访问 WebSocketSession。

---

## 17. 与后端 B 的接口

你负责的表和后端 B 需要读取的关系：

- B 从 `study_plan/study_task` 生成通知。
- B 从 `user_study_goal` 获取考试节点。
- B 从 `chat_message` 获取周报提问数。
- B 使用你维护的 `notification:*` 权限常量。
- B 使用你维护的 `TYPE_NOTIFICATION_CREATED` 常量。

你必须保证以下列存在且可查询：

```text
study_task.user_id
study_task.status
study_task.due_at
study_task.deleted
study_task.plan_date
study_task.subject
study_task.completed_at
study_task.estimated_minutes
```

如果后端 B 需要新增索引或修改 V13，必须联系你，不要直接改 V13。

---

## 18. 测试

### 18.1 StudyPlanServiceTest

- 空计划结构
- 已有计划不重复生成
- 无备考目标返回 10000
- 逾期只由服务端计算
- summary 统计正确

### 18.2 StudyTaskServiceTest

- TODO → COMPLETED
- COMPLETED → TODO
- 老 version 返回 409
- 他人任务 10009
- 不存在 404

### 18.3 RecommendationServiceTest

- 最多 3 条
- score 排序
- id 去重
- 接受推荐创建 1 个任务
- 同推荐再次接受返回原任务
- DISMISSED 接受返回 409
- 他人推荐 10009

### 18.4 API Contract Test

使用 Standalone MockMvc 校验：

```text
$.data.planDate
$.data.daysUntilExam
$.data.summary.completedTasks
$.data.tasks[0].overdue
$.data.tasks[0].version
$.data.items
$.data.generatedAt
```

反射校验权限注解：

```text
@SaCheckPermission
```

### 18.5 运行

```powershell
cd backend
mvn test
mvn -DskipTests package
```

---

## 19. 手工验证

启动：

```powershell
cd deploy
docker compose up -d mysql redis rabbitmq

cd ../backend
mvn spring-boot:run
```

检查：

```text
/api/v1/health/ready
/swagger-ui/index.html
```

权限 SQL：

```sql
SELECT p.perm_code
FROM sys_role r
JOIN sys_role_permission rp ON rp.role_id = r.id
JOIN sys_permission p ON p.id = rp.permission_id
WHERE r.role_code = 'STUDENT'
  AND (
    p.perm_code LIKE 'recommendation:%'
    OR p.perm_code LIKE 'notification:%'
  );
```

手工顺序：

1. 学生登录。
2. GET 今日计划。
3. 无学习目标时生成计划返回 10000。
4. 创建目标后生成今日计划。
5. 重复生成不重复建计划。
6. 修改任务版本。
7. 旧版本返回 409。
8. 查询推荐。
9. 接受推荐。
10. 重放同一 Idempotency-Key。
11. 换 Key 再次接受同一推荐。
12. 两次都返回同一个 task。
13. 忽略推荐。

---

## 20. 提交与 PR

### 20.1 基础 PR

分支：

```text
feat/backend-study-foundation
```

只提交：

```text
V13
V14
PermissionConstants
RoleConstants
RealtimeProtocol
基础实体和 Mapper 方法声明
```

基础 PR 模板：

```markdown
## 本次修改

- V13 计划/任务/推荐表
- V14 推荐和通知权限
- 权限与实时事件常量
- 基础实体和 Mapper 声明

## 验证

- [ ] mvn test
- [ ] Flyway V13/V14
- [ ] STUDENT 已获得四项权限

## 给后端 B

V13/V14：
RealtimeProtocol：
可读取的表：
```

### 20.2 功能 PR

基础 PR 合并后，从最新 `main` 创建：

```text
feat/backend-study-core
```

建议提交：

```text
feat(backend): 实现今日计划与任务接口
feat(backend): 实现导学推荐与接受幂等
test(backend): 补充计划推荐接口契约测试
```

添加文件时不要 `git add .`：

```powershell
git add backend/src/main/java/com/group4/kaoyan/modules/studyplan
git add backend/src/main/java/com/group4/kaoyan/modules/recommendation
git add backend/src/main/resources/mapper/studyplan
git add backend/src/main/resources/mapper/recommendation
git add backend/src/test/java/com/group4/kaoyan/modules/studyplan
git add backend/src/test/java/com/group4/kaoyan/modules/recommendation
```

功能 PR 模板：

```markdown
## 本次修改

- 今日计划与任务接口
- 推荐查询/接受/忽略
- recommendation.updated 推送

## 范围

- [x] 只修改后端 A 所属文件
- [ ] 未修改通知、周报、调度
- [ ] 未修改 frontend
- [ ] 未修改基础 PR 已合并文件

## 验证

- [ ] mvn test
- [ ] 任务版本冲突 409
- [ ] 接受推荐幂等
- [ ] 权限注解
```

---

## 21. 完成标准

- [ ] V13、V14 执行成功
- [ ] 四项权限进入字典
- [ ] STUDENT 拥有四项权限
- [ ] `RealtimeProtocol` 两个常量存在
- [ ] GET today 返回契约 JSON
- [ ] 生成计划幂等
- [ ] 任务状态版本控制正确
- [ ] 逾期由服务端计算
- [ ] 推荐最多 3 条
- [ ] 接受推荐双重幂等
- [ ] recommendation.updated 可推送
- [ ] `mvn test` 通过
- [ ] `mvn -DskipTests package` 通过
- [ ] PR 已通知后端 B 和前端 A/B

---

## 22. 第一条执行消息

> 你负责后端 A，需要提交两个 PR。第一个从最新 `main` 创建 `feat/backend-study-foundation`，只交 V13、V14、PermissionConstants、RoleConstants、RealtimeProtocol 和基础实体/Mapper 声明，合并后通知后端 B。第二个重新更新 `main` 后创建 `feat/backend-study-core`，实现完整计划、任务和推荐接口。不要做通知、周报、定时任务或通知推送。两个 PR 都要通过 `mvn test`，个人数据不能用会放行管理员的 `requireSelf`。
