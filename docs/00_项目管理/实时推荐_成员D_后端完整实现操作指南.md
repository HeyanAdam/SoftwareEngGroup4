# 成员 D：AI 答疑实时推荐后端完整实现指南

> 角色：实时推荐后端负责人
>
> 个人分支：`feat/realtime-recommendation-backend`
>
> 分支基线：`integration/realtime-recommendation`
>
> 必读契约：[实时推荐共同契约与集成分支](./实时推荐_00_共同契约与集成分支.md)

---

## 1. 你负责的完整部分

从“助手回答完成”到“推荐进入学习计划并可答题回写”的后端闭环全部由你负责：

1. 答疑完成事件。
2. 知识点识别。
3. 学习事件写入。
4. 知识点掌握状态。
5. 薄弱度计算。
6. 题库候选检索和排序。
7. `generateCHAT`。
8. 推荐持久化和去重。
9. 一键接受推荐创建今日任务。
10. 推荐来源和题目绑定。
11. `dueAt` 计算。
12. 学习计划实时推送。
13. 开始练习和提交答案。
14. 答题结果回写。
15. 权限、幂等、测试和真实环境验收。

---

## 2. 开工前置检查

只有以下条件满足才开工：

- 知识库集成分支已合入 `main`。
- 知识点和题库表已经存在。
- 题库 API 已经可用。
- `RetrievalService` 能返回知识点 ID。
- `RecommendationService` 已有查询、接受和忽略基础。
- `ChatStreamService` 能拿到助手消息 ID。
- 通知定时任务能扫描 `study_task.due_at`。

创建分支：

```powershell
git fetch origin
git switch integration/realtime-recommendation
git pull --ff-only origin integration/realtime-recommendation
git switch -c feat/realtime-recommendation-backend
```

第一条提交只做：

- 数据迁移。
- DTO 和枚举。
- API 契约样例。
- 通知 E 开工。

---

## 3. 第一步：数据迁移

从集成分支确认最大 Flyway 版本号后使用下一个连续编号。

### 3.1 学习事件

```sql
CREATE TABLE learning_event (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  event_type VARCHAR(40) NOT NULL,
  source_type VARCHAR(32) NOT NULL,
  source_id BIGINT NULL,
  message_id BIGINT NULL,
  knowledge_point_id BIGINT NULL,
  intent VARCHAR(40) NULL,
  confidence DECIMAL(5,4) NULL,
  value DECIMAL(8,4) NULL,
  idempotency_key VARCHAR(191) NOT NULL,
  occurred_at DATETIME NOT NULL,
  create_time DATETIME NOT NULL,
  UNIQUE KEY uk_learning_event_idem (idempotency_key),
  KEY idx_learning_event_user_kp_time (user_id, knowledge_point_id, occurred_at),
  KEY idx_learning_event_message (message_id)
);
```

### 3.2 知识点状态

```sql
CREATE TABLE user_knowledge_state (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  knowledge_point_id BIGINT NOT NULL,
  mastery_score DECIMAL(5,4) NOT NULL DEFAULT 0,
  short_term_confusion DECIMAL(5,4) NOT NULL DEFAULT 0,
  evidence_count INT NOT NULL DEFAULT 0,
  question_count_7d INT NOT NULL DEFAULT 0,
  wrong_count_7d INT NOT NULL DEFAULT 0,
  repeated_count_7d INT NOT NULL DEFAULT 0,
  last_event_at DATETIME NULL,
  last_recommended_at DATETIME NULL,
  version INT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  UNIQUE KEY uk_user_kp_state (user_id, knowledge_point_id),
  KEY idx_kp_state_weak (user_id, mastery_score, last_event_at)
);
```

### 3.3 题目尝试

```sql
CREATE TABLE question_attempt (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  question_id BIGINT NOT NULL,
  recommendation_id BIGINT NULL,
  task_id BIGINT NULL,
  answer TEXT NULL,
  correct TINYINT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'STARTED',
  started_at DATETIME NOT NULL,
  submitted_at DATETIME NULL,
  duration_seconds INT NULL,
  UNIQUE KEY uk_attempt_user_recommendation (user_id, recommendation_id),
  KEY idx_attempt_user_time (user_id, started_at)
);
```

### 3.4 扩展推荐

新增字段或增加关联表：

```text
knowledge_point_id
question_id
reason_code
difficulty
suggested_due_at
```

### 3.5 扩展任务

```text
knowledge_point_id
question_id
source_type
source_id
```

`source_type` 第一版支持：

```text
RECOMMENDATION
QUESTION
MANUAL
```

---

## 4. 第二步：答疑完成事件

不要在每次 `delta` 时处理。

在助手消息最终落库后发布：

```java
record ChatAnswerCompleted(
    Long userId,
    Long conversationId,
    Long userMessageId,
    Long assistantMessageId,
    String question,
    String answer,
    List<Long> referencedDocumentIds,
    List<Long> referencedKnowledgePointIds
) {}
```

要求：

- 在事务提交后发布。
- 使用 `assistantMessageId` 幂等。
- 发布失败只记录 WARN，不能把已完成的答疑改成失败。
- 后台消费者不得依赖 `StpUtil` 线程上下文。
- 所有用户身份由事件显式携带。

推荐处理不能长时间阻塞聊天线程。

---

## 5. 第三步：知识点识别

创建 `KnowledgePointResolver`。

优先级：

1. 引用切片带 `knowledge_point_id`。
2. 知识点别名精确匹配。
3. 结构化分类模型从已有知识点中选择。
4. 无法确认时返回空。

分类结果：

```java
record KnowledgePointClassification(
    Long knowledgePointId,
    String intent,
    BigDecimal confidence
) {}
```

规则：

- 模型只能返回知识库契约定义的知识点 ID。
- `confidence >= 0.75`：写入事件。
- `0.55 <= confidence < 0.75`：写为待确认，不提高长期薄弱。
- `< 0.55`：不推荐。
- 单次提问不能直接标记长期薄弱。

---

## 6. 第四步：学习事件

实现：

```text
LearningEventService.record(command)
```

要求：

- `idempotencyKey` 唯一。
- 重复事件返回已有记录。
- 事务内校验用户、消息和知识点。
- 前端点击事件与后端业务事实分开。
- 推荐曝光/点击允许前端上报，但提问和答题结果必须由后端生成。

在答疑完成时写入：

```text
QUESTION_ASKED
QUESTION_CLASSIFIED
```

学生点击“没看懂”时写：

```text
ANSWER_NOT_HELPFUL
```

---

## 7. 第五步：更新知识点状态

实现 `KnowledgeStateService`。

更新逻辑：

```text
读取现有状态
→ 应用本次事件
→ 计算近期重复/错误
→ 更新 mastery 和 confusion
→ clamp 到 0..1
→ version + 1
```

第一版权重：

```text
重复提问 +0.15
连续追问 +0.10
回答负反馈 +0.20
练习答错 +0.25
同类变式答错 +0.35
基础题答对 mastery +0.10
变式题答对 mastery +0.20
```

时间衰减：

```text
7 天未出现的短期困惑降低 20%
14 天未出现的困惑降低 40%
```

不要对前端暴露过度精确的伪科学分数。推荐 API 可返回标签：

```text
继续巩固
针对练习
专项突破
```

---

## 8. 第六步：题库候选检索

创建 `QuestionRecommendationService`。

硬过滤：

```text
subject 匹配
knowledge_point_id 匹配
APPROVED
PUBLISHED
最近 7 天未做过
最近 24 小时未推荐过
```

候选排序：

```text
知识点匹配 40%
困惑类型匹配 25%
难度适配 15%
新颖度 10%
历史正确率修正 10%
```

难度：

| 状态 | 首选 |
|---|---|
| 刚接触或低掌握 | 概念判断题 |
| 条件混淆 | 条件辨析题 |
| 基础不牢 | 基础计算题 |
| 基础正确 | 同类变式题 |
| 连续正确 | 综合应用题 |

限制：

- 最多返回 3 条。
- 同知识点 24 小时最多主动推荐一次。
- 同题 7 天不重复。
- 没有合格题时返回 `KNOWLEDGE_POINT`，不能伪造题目。

---

## 9. 第七步：实现 `generateCHAT`

当前空实现：

```java
public List<UserRecommendation> generateCHAT(Long userId, Long contextId) {
    return Collections.emptyList();
}
```

替换为：

```text
contextId = assistantMessageId
→ 校验消息属于 user
→ 获取用户问题、答案、引用
→ KnowledgePointResolver
→ LearningEventService
→ KnowledgeStateService
→ QuestionRecommendationService
→ 生成 1～3 条 UserRecommendation
```

去重键：

```text
CHAT:{userId}:{assistantMessageId}:{recommendationType}:{questionIdOrKpId}
```

推荐标题示例：

```text
完成 1 道全概率公式判断题
```

理由必须来自真实证据：

```text
最近 7 天重复提问 2 次
当前意图为条件混淆
练习难度匹配当前掌握程度
```

不要让 LLM 决定学生薄弱，也不要让 LLM 编造题目。

---

## 10. 第八步：推送推荐

生成后通过 `RealtimeDeliveryPort` 推送：

```text
recommendation.updated
```

payload 必须带：

```text
scene = CHAT
contextType = MESSAGE
contextId = assistantMessageId
items
```

推送失败只记 WARN，REST 仍可恢复。

---

## 11. 第九步：接受推荐并创建任务

修改现有接受接口：

```http
POST /api/v1/recommendations/{id}/accept
```

接收：

```json
{
  "targetDate": "2026-11-28"
}
```

当前后端没有读取 `targetDate`，必须补上。

流程：

```text
校验推荐归属和状态
→ 已有 acceptedTaskId 返回原任务
→ 获取目标日期计划
→ 创建任务
→ 写入 questionId、knowledgePointId、source
→ 计算 dueAt
→ 更新推荐 ACCEPTED
→ 事务提交
→ 推送 study-plan.updated
```

`dueAt` 必须非空。建议：

```text
Math.max(当前时间 + 题目时长 + 10 分钟, 下一个半小时时间)
```

最晚不晚于当天 23:00；已过 23:00 时返回明确提示并建议加入明日计划。

任务状态默认 `TODO`，优先级建议 90。

---

## 12. 第十步：练习接口

### 获取题目

```http
GET /api/v1/questions/{id}/practice
```

不返回答案。

### 开始尝试

```http
POST /api/v1/question-attempts
```

### 提交尝试

```http
POST /api/v1/question-attempts/{attemptId}/submit
```

提交逻辑：

```text
校验 attempt 属于当前用户
→ 校验状态 STARTED
→ 对比答案
→ 保存正确性和耗时
→ 写入 EXERCISE_CORRECT/WRONG
→ 更新知识点状态
→ 返回答案、解析和掌握标签
```

同一尝试只能提交一次。

---

## 13. 第十一步：权限、幂等和安全

权限：

```text
推荐查询/接受/忽略：recommendation:view/update
答疑：chat:send
题目练习：question:view
任务更新：study-task:update
```

安全：

- 不信任前端 userId。
- 推荐、消息、题目和任务都校验当前用户。
- 取题接口不泄露答案。
- 不把其他会话的推荐推给当前会话。
- 不返回未发布题目和文档。

---

## 14. 第十二步：测试

必须覆盖：

### 答疑触发

- 回答完成才生成。
- 不依赖 `StpUtil`。
- 重试同一 message 不重复。
- 无知识点返回空。
- 低置信度不提高长期薄弱。

### 推荐

- 只返回已发布题。
- 同题去重。
- 冷却生效。
- 排序正确。
- 没有题时推荐知识点。

### 接受

- 同一幂等 Key 不重复。
- 不同 Key 重复接受返回同任务。
- dueAt 非空。
- task source/questionId 正确。
- 事务提交后才推送。

### 答题

- 不能重复提交。
- 答错提高弱点。
- 答对提高 mastery。
- 其他用户不能访问 attempt。

运行：

```powershell
cd backend
mvn test
mvn -DskipTests package
```

---

## 15. 真实联调

和 E 一起完成：

1. 学生提问“全概率公式为什么要分类？”
2. 后端识别知识点。
3. 右侧出现真实推荐。
4. 点击一键加入今日计划。
5. 学习计划立即出现任务。
6. 任务有截止时间。
7. 定时器提前 30 分钟提醒。
8. 从任务开始练习。
9. 提交错误答案。
10. 薄弱状态提高。
11. 再次答疑推荐变式题。

---

## 16. 完成标准

- [ ] 学习事件和知识点状态表完成。
- [ ] 答疑完成后异步生成推荐。
- [ ] 知识点识别来自真实知识库。
- [ ] 推荐来自真实已发布题库。
- [ ] `generateCHAT` 不再返回固定空列表。
- [ ] 一键接受只创建一个任务。
- [ ] 新任务有 dueAt、题目和知识点来源。
- [ ] 推荐和学习计划实时更新。
- [ ] 练习和答题结果回写完成。
- [ ] 重复提问、低反馈和答错能更新弱点。
- [ ] 权限、幂等和安全测试通过。
- [ ] 与 E 完成真实环境全链路验收。
