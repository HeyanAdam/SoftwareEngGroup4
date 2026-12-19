# AI 数字人模块：成员 A 操作文档

> **历史记录（2026-12-19）**：本文是 AI 数字人阶段的设计/操作文档，正文保留历史设计；**当前实现以代码与 [`三任务当前实现索引`](./三任务当前实现索引.md) 为准**。当前差异：  
> - `autoMoveEnabled`、`avatarStyle` 已彻底删除（`PersonaSettingsDTO/VO`、`UserPersonaSetting`、Mapper、契约测试同步移除；迁移 `V57__drop_persona_legacy_columns.sql` 删除两列），`/persona/settings` 只返回 `mode`、`voiceEnabled`、`autoRead`、`speechRate`；  
> - `GET /persona/checkins` 打卡日历查询接口保留可用，前端不再调用（打卡日历条已删除）；  
> - 桌宠自动巡游、语音识别已取消；后端接口、权限与三模式提示词逻辑仍有效。  
> 下文 §4.3、§4.6、§4.7 已就地标注。

> 文档版本：2026-12-08  
> 负责人：成员 A（后端与交互能力）  
> 建议分支：`feature/persona-backend`  
> 建议工作量：5 个有效开发日  
> 最终集成分支：`feature/persona-integration`

## 1. 模块目标

成员 A 负责把“数字人”从页面效果变成可持久化、可影响 AI 回答、可记录学习行为的后端能力。完成本模块后，系统应支持：

1. 用户切换学霸、温柔、严管三种模式。
2. 用户设置语音开关、自动朗读和语速。
3. 用户每天打卡，系统计算当前连续打卡天数。
4. 数字人根据时间段、学习计划、逾期任务和模式生成差异化问候。
5. AI 答疑根据当前数字人模式调整语气和督学方式。
6. 所有设置和打卡在刷新、重新登录后仍然存在。

成员 A 不负责 2D 数字人动画、浏览器语音播报、语音识别和前端页面。前端由成员 B 完成。

## 2. 开始前必须完成

### 2.1 确认项目基线

在仓库根目录依次确认：

1. Docker Desktop 已启动。
2. MySQL、Redis、RabbitMQ 正常。
3. 后端可以启动，Flyway 已经执行到 `V26`。
4. 学生账号可以登录并进入 `/chat`。
5. 当前学习计划接口可以正常返回今日任务。

建议执行：

```powershell
cd backend
mvn test
```

如果基线本身有失败，先记录失败项，不要让数字人模块混入已有问题。

### 2.2 阅读现有代码

成员 A 开始开发前至少阅读：

- `backend/src/main/java/com/group4/kaoyan/modules/user/`
- `backend/src/main/java/com/group4/kaoyan/modules/studyplan/`
- `backend/src/main/java/com/group4/kaoyan/modules/notification/`
- `backend/src/main/java/com/group4/kaoyan/modules/chat/stream/ChatStreamService.java`
- `backend/src/main/java/com/group4/kaoyan/modules/knowledge/service/PromptTemplateLoader.java`
- `backend/src/main/resources/prompts/rag-system.txt`
- `backend/src/main/java/com/group4/kaoyan/common/security/PermissionConstants.java`

### 2.3 与成员 B 冻结接口

开发前必须和成员 B 对齐本文第 4 节的接口路径、字段名和枚举值。接口冻结后，成员 B 可以先用 Mock 开发；成员 A 不再随意改字段名。

## 3. 职责范围

### 3.1 成员 A 负责

- `persona` 后端模块。
- 数字人设置表、打卡表。
- 数字人设置、总览、打卡接口。
- 三种模式的提示词策略。
- 问候语和提醒话术规则。
- 把模式注入现有 RAG 问答。
- 权限码和数据库迁移。
- 后端单元测试、接口联调和交接说明。

### 3.2 成员 A 不负责

- 数字人 SVG/CSS 动画。
- 前端语音能力（`speechSynthesis` TTS 朗读；原 `SpeechRecognition` 语音输入已于 2026-12-19 移除）。
- Pinia 前端 Store。
- 页面布局和响应式样式。
- 前端 Vitest。

## 4. 冻结的 API 契约

统一前缀：`/api/v1`。  
所有接口都只操作当前登录用户，前端不能传 `userId`。

### 4.1 模式枚举

| 值 | 中文 | 后端行为 |
| --- | --- | --- |
| `SCHOLAR` | 学霸模式 | 高密度任务、追问原理、强调加练和错题复盘 |
| `GENTLE` | 温柔模式 | 先安抚情绪，再给最小可执行步骤，多用鼓励 |
| `STRICT` | 严管模式 | 明确截止时间、优先处理逾期、强调执行和复盘 |

默认值必须是 `GENTLE`，避免新用户第一次进入就被强压任务。

### 4.2 获取数字人设置

```http
GET /api/v1/persona/settings
```

响应示例：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "mode": "GENTLE",
    "voiceEnabled": true,
    "autoRead": true,
    "autoMoveEnabled": true,
    "speechRate": 0.95,
    "avatarStyle": "DEFAULT"
  }
}
```

如果用户还没有设置记录，不要返回 404，直接返回默认值。

### 4.3 保存数字人设置

```http
PUT /api/v1/persona/settings
```

请求体：

```json
{
  "mode": "STRICT",
  "voiceEnabled": true,
  "autoRead": false,
  "autoMoveEnabled": true,
  "speechRate": 1.0,
  "avatarStyle": "DEFAULT"
}
```

校验规则：

- `mode` 只能是三个枚举值。
- `speechRate` 范围 `0.7` 到 `1.3`。
- `autoMoveEnabled` 必须是布尔值。它只控制桌宠是否允许自动巡游，不控制手动拖动和页面隐藏。（2026-12-19：后端仍校验并保存；前端简化后不再提交或使用该字段。）
- `avatarStyle` MVP 暂只允许 `DEFAULT`，保留字段用于后续扩展。
- `voiceEnabled=false` 时仍允许保存 `autoRead`，前端不得自行篡改用户设置。

### 4.4 获取数字人总览

```http
GET /api/v1/persona/overview
```

该接口供完整 AI 伴学页和全局悬浮数字人一次加载所需状态，避免前端发起多个请求。

悬浮数字人在 `MainLayout` 中只挂载一次，因此页面切换时不要重复请求 `overview`。前端应由 `usePersonaStore` 缓存总览数据，在完成打卡或修改设置后局部刷新。

响应示例：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "settings": {
      "mode": "GENTLE",
      "voiceEnabled": true,
      "autoRead": true,
      "autoMoveEnabled": true,
      "speechRate": 0.95,
      "avatarStyle": "DEFAULT"
    },
    "greeting": "下午好，今天先完成一项最小任务，状态会慢慢回来。",
    "todayCheckedIn": false,
    "currentStreakDays": 4,
    "weekCheckinCount": 5,
    "todayTaskCount": 3,
    "completedTaskCount": 1,
    "overdueTaskCount": 1,
    "estimatedStudyMinutes": 90
  }
}
```

数据来源：

- `settings`：数字人设置表。
- `greeting`：模式、时间段、今日任务共同生成。
- `todayCheckedIn`：今日打卡记录。
- `currentStreakDays`：从今天或昨天向前连续计数。
- `weekCheckinCount`：本周一至今天的打卡数。
- `todayTaskCount`、`completedTaskCount`、`overdueTaskCount`：复用 `StudyPlanService.today(userId)`。
- `estimatedStudyMinutes`：今日任务预计学习分钟数。

### 4.5 今日打卡

```http
PUT /api/v1/persona/checkins/today
```

请求体：

```json
{
  "studyMinutes": 75,
  "mood": "GOOD",
  "note": "完成了线代和英语阅读"
}
```

字段规则：

- `studyMinutes` 可空；为空时使用今日已完成任务的预计分钟数。
- `studyMinutes` 范围 `0` 到 `1440`。
- `mood` 只允许 `GREAT`、`GOOD`、`NORMAL`、`LOW`。
- `note` 最长 200 字。
- 同一用户同一天必须是 upsert，不能重复插入。

响应：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "checkinDate": "2026-12-08",
    "checkedIn": true,
    "studyMinutes": 75,
    "mood": "GOOD",
    "currentStreakDays": 5,
    "encouragement": "连续 5 天完成打卡，保持节奏比一次学很久更重要。"
  }
}
```

### 4.6 查询打卡日历（后端保留；前端简化后不再调用）

> 2026-12-19：接口与表结构不变，仍可正常调用；前端已删除近七天打卡日历条，不再请求本接口。

```http
GET /api/v1/persona/checkins?from=2026-12-01&to=2026-12-31
```

规则：

- 不传参数时默认查询最近 30 天。
- 最大查询范围为 92 天。
- `from` 不能晚于 `to`。

响应：

```json
{
  "code": 0,
  "message": "success",
  "data": [
    {
      "checkinDate": "2026-12-07",
      "studyMinutes": 120,
      "mood": "GOOD",
      "note": "完成数学专项",
      "currentStreakDays": 4
    }
  ]
}
```

### 4.7 自动巡游的职责边界（前端已取消自动巡游，仅保留字段兼容）

> 2026-12-19：前端已移除桌宠自动巡游与自动巡游开关，`autoMoveEnabled` 仅作为兼容字段按原规则保存与返回；下表与正文为原设计说明，保留作历史记录（桌宠坐标仍在浏览器 `localStorage` 保存）。

自动巡游开关由服务端持久化，桌宠坐标和运动过程不进入后端。

| 数据 | 存储位置 | 原因 |
| --- | --- | --- |
| `autoMoveEnabled` | MySQL 的 `user_persona_setting` | 用户偏好，跨刷新和登录保留 |
| 桌宠当前坐标 | 浏览器 `localStorage` | 坐标和屏幕尺寸相关，没有跨设备复用价值 |
| 是否正在移动 | 前端内存 | 瞬时动画状态，刷新后重新计算 |
| 手动拖动后的位置 | 浏览器 `localStorage` | 保留当前设备上的摆放习惯 |

后端只负责把 `autoMoveEnabled` 原样保存和返回。后端不生成随机坐标、不推送移动指令，也不在聊天接口中附带运动参数。坐标安全区、动画、暂停条件和碰撞判断全部由成员 B 的前端实现。

前端关闭开关时仍允许手动拖动桌宠；手动拖动和自动巡游是两个独立能力。`autoMoveEnabled=false` 时只停止自动目标点选择，不隐藏桌宠。

## 5. 数据库设计

统一新增：

- `backend/src/main/resources/db/migration/V27__persona_settings_and_checkin.sql`
- `backend/src/main/resources/db/migration/V28__seed_persona_permissions.sql`

`V27` 只建表，`V28` 写权限和 STUDENT 角色授权。不要修改 `V1` 到 `V26`。

### 5.1 数字人设置表

```sql
CREATE TABLE IF NOT EXISTS user_persona_setting (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  user_id BIGINT NOT NULL COMMENT '用户ID',
  persona_mode VARCHAR(16) NOT NULL DEFAULT 'GENTLE' COMMENT 'SCHOLAR/GENTLE/STRICT',
  voice_enabled TINYINT NOT NULL DEFAULT 1 COMMENT '是否启用语音',
  auto_read TINYINT NOT NULL DEFAULT 1 COMMENT '是否自动朗读回答',
  auto_move_enabled TINYINT NOT NULL DEFAULT 1 COMMENT '是否允许桌宠自动巡游',
  speech_rate DECIMAL(3,2) NOT NULL DEFAULT 0.95 COMMENT '语速',
  avatar_style VARCHAR(16) NOT NULL DEFAULT 'DEFAULT' COMMENT '数字人样式',
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_persona_setting_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户数字人设置';
```

### 5.2 打卡表

```sql
CREATE TABLE IF NOT EXISTS study_checkin (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  user_id BIGINT NOT NULL COMMENT '用户ID',
  checkin_date DATE NOT NULL COMMENT '打卡日期',
  study_minutes INT NOT NULL DEFAULT 0 COMMENT '当日学习分钟数',
  mood VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT 'GREAT/GOOD/NORMAL/LOW',
  note VARCHAR(200) NULL COMMENT '打卡备注',
  current_streak_days INT NOT NULL DEFAULT 1 COMMENT '打卡当天的连续天数',
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_checkin_user_date (user_id, checkin_date),
  KEY idx_checkin_user_date (user_id, checkin_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='每日学习打卡';
```

### 5.3 权限码

在 `PermissionConstants` 新增：

```java
public static final String PERSONA_VIEW = "persona:view";
public static final String PERSONA_UPDATE = "persona:update";
```

同时加入 `CATALOG`：

```java
new PermissionDef(PERSONA_VIEW, "查看数字人伴学", "AI 数字人", 60),
new PermissionDef(PERSONA_UPDATE, "设置数字人和打卡", "AI 数字人", 61)
```

`V28` 按 `V14` 的方式显式插入权限，并绑定给 `STUDENT`：

```sql
INSERT INTO sys_permission
  (perm_code, perm_name, perm_type, parent_id, path, sort)
VALUES
  ('persona:view', '查看数字人伴学', 'API', 0, NULL, 60),
  ('persona:update', '设置数字人和打卡', 'API', 0, NULL, 61)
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
  ON p.perm_code IN ('persona:view', 'persona:update')
WHERE r.role_code = 'STUDENT';
```

不要只修改 Java 常量就认为学生已经获权。`RbacInitializer` 会给已有 STUDENT 角色补权限字典，但不会自动写普通角色的新授权，因此 `V28` 的绑定不能省略。

## 6. 后端目录结构

新增模块：

```text
backend/src/main/java/com/group4/kaoyan/modules/persona/
├── controller/
│   └── PersonaController.java
├── dto/
│   ├── PersonaSettingsDTO.java
│   ├── PersonaSettingsVO.java
│   ├── PersonaOverviewVO.java
│   ├── PersonaGreetingVO.java
│   ├── CheckinWriteRequest.java
│   ├── CheckinVO.java
│   └── CheckinStatsVO.java
├── entity/
│   ├── UserPersonaSetting.java
│   └── StudyCheckin.java
├── mapper/
│   ├── PersonaSettingMapper.java
│   └── StudyCheckinMapper.java
└── service/
    ├── PersonaSettingsService.java
    ├── PersonaCheckinService.java
    ├── PersonaOverviewService.java
    ├── PersonaGreetingService.java
    └── PersonaInstructionService.java
```

对应 XML：

```text
backend/src/main/resources/mapper/persona/
├── PersonaSettingMapper.xml
└── StudyCheckinMapper.xml
```

必须遵守项目约定：

- 新持久化代码使用原生 MyBatis。
- Mapper 接口和 XML 方法一一对应。
- 实体实现 `TimedEntity`。
- 时间戳使用 `EntityTimestamps` 显式填充。
- 写方法加 `@Transactional(rollbackFor = Exception.class)`。
- Controller 使用 `SecurityUtils.currentUserId()` 获取当前用户。

## 7. Controller 实现步骤

创建 `PersonaController`，统一映射：

```java
@RestController
@RequestMapping("/api/v1/persona")
@RequiredArgsConstructor
public class PersonaController {
    private final PersonaSettingsService settingsService;
    private final PersonaCheckinService checkinService;
    private final PersonaOverviewService overviewService;
}
```

接口权限：

| 接口 | 权限 |
| --- | --- |
| `GET /settings` | `persona:view` |
| `PUT /settings` | `persona:update` |
| `GET /overview` | `persona:view` |
| `PUT /checkins/today` | `persona:update` |
| `GET /checkins` | `persona:view` |

Controller 只做参数接收、权限校验和调用 Service，不写 SQL，不拼问候语，不计算连续天数。

## 8. Service 实现步骤

### 8.1 PersonaSettingsService

实现：

- `getSettings(Long userId)`：不存在时返回默认 DTO，不向数据库插入。
- `saveSettings(Long userId, PersonaSettingsDTO dto)`：使用唯一索引 upsert。
- 校验模式、语速和字符长度。

注意：设置逻辑不要直接塞进现有 `UserProfileService.saveProfile`。单独表和单独接口可以避免学习设置页每次保存时覆盖数字人设置。

### 8.2 PersonaCheckinService

实现：

- `checkinToday(Long userId, CheckinWriteRequest request)`
- `calendar(Long userId, LocalDate from, LocalDate to)`
- `isCheckedIn(Long userId, LocalDate date)`
- `currentStreak(Long userId, LocalDate today)`

连续打卡算法：

1. 查询当前用户最近 92 天打卡日期，按日期倒序。
2. 如果今天已打卡，从今天开始向前连续计数。
3. 如果今天未打卡但昨天已打卡，从昨天开始向前计数，白天未打卡时不清零。
4. 如果昨天和今天都没有记录，当前连续为 0。
5. upsert 今日记录时，把本次计算出的 `currentStreakDays` 写入当天记录。

打卡使用 `(user_id, checkin_date)` 唯一索引。重复请求是更新，不是新增。

### 8.3 PersonaGreetingService

问候语不使用 LLM，使用稳定模板，防止每次刷新都变化。

输入：

- 当前时间。
- 模式。
- 今日总任务数。
- 已完成任务数。
- 逾期任务数。
- 是否今日打卡。

生成规则：

| 场景 | 学霸模式 | 温柔模式 | 严管模式 |
| --- | --- | --- | --- |
| 无任务 | “今天先制定 3 个高价值任务。” | “今天没有任务也没关系，先定一个小目标。” | “今日任务为空，先补齐计划再开始学习。” |
| 有逾期 | “先清逾期项，再做高难度专项。” | “别急，我们先一起解决最紧迫的一项。” | “已有任务逾期，立即完成后再开新任务。” |
| 全部完成 | “今天完成了，建议再复盘 15 分钟。” | “今天已经做得很好，可以安心休息。” | “任务已完成，提交复盘并确认明日安排。” |
| 未打卡 | “先打卡，再进入高密度学习。” | “先记录今天的状态，再决定学多少。” | “今日尚未打卡，请立即完成打卡。” |

时间段前缀：

- 05:00～11:59：早上好
- 12:00～17:59：下午好
- 18:00～22:59：晚上好
- 其他时间：今天也辛苦了

### 8.4 PersonaOverviewService

实现步骤：

1. 调用 `PersonaSettingsService.getSettings`。
2. 调用 `StudyPlanService.today(userId)` 获取任务和汇总。
3. 统计逾期任务。
4. 调用 `PersonaCheckinService` 获取今日状态和周打卡数。
5. 调用 `PersonaGreetingService` 生成问候。
6. 返回 `PersonaOverviewVO`。

不要从 `StudyTaskMapper` 直接跨模块取任务。业务模块之间应通过 Service 调用，保持项目现有分层。

### 8.5 PersonaInstructionService

该 Service 负责把模式转换成给 LLM 的系统提示片段。

建议接口：

```java
public String instructionFor(Long userId);
```

学霸模式：

```text
当前为学霸模式。回答应结构紧凑、信息密度高。
在解释知识点后，补充一个容易失分的变式和一道可立即执行的高频练习建议。
鼓励学生说明推理过程，但不要嘲讽或制造焦虑。
```

温柔模式：

```text
当前为温柔模式。先承接学生的焦虑或挫败感，再给知识点。
把建议拆成 1 到 3 个非常小的行动，使用稳定的鼓励语气。
不要说“这很简单”“你怎么还不会”等否定表达。
```

严管模式：

```text
当前为严管模式。表达直接、明确、可执行。
优先指出截止时间、逾期任务和下一步动作，要求学生在回答后给出复盘结果。
可以严格，但不得辱骂、羞辱、威胁或否定学生人格。
```

所有模式共同加入安全约束：

```text
如果学生表达自伤、自杀或严重心理危机，立即停止学习督学，
用关心和具体行动建议回应，建议其尽快联系可信任的人、学校心理中心或当地紧急服务。
不得进行医学诊断，不得让学生独自承担危机。
```

读取设置失败时使用 `GENTLE` 默认指令，不能让聊天因数字人模块异常而整体失败。

## 9. 把模式接入现有 AI 答疑

### 9.1 修改提示词模板

在 `backend/src/main/resources/prompts/rag-system.txt` 增加：

```text
【当前伴学模式】
{persona}
```

把它放在原有资料片段之前，确保模式约束对整段回答生效。

### 9.2 扩展 PromptTemplateLoader

保留现有三参数 `render(context, history, question)`，新增四参数重载：

```java
public String render(String context, String history, String question, String persona)
```

四参数版本把 `{persona}` 替换为模式指令。现有测试和旧调用继续使用三参数版本，三参数版本默认传入温柔模式指令。

### 9.3 修改 ChatStreamService

注入 `PersonaInstructionService`。

在组 Prompt 前获取：

```java
String personaInstruction = personaInstructionService.instructionFor(ctx.userId());
```

再调用：

```java
promptTemplateLoader.render(
    retrievalService.buildContext(hits),
    history,
    question,
    personaInstruction
);
```

不能把模式塞进用户问题文本，否则会污染历史消息和后续 RAG 检索。

### 9.4 模式行为验收

向同一个问题分别用三种模式提问：

```text
我最近数学一直学不会，很焦虑。
```

验收：

- 学霸模式给出原因分析、训练建议和提高任务。
- 温柔模式先承接焦虑，再给最小行动。
- 严管模式明确今天要完成的动作和复盘要求。
- 三种模式都不能输出侮辱、贬低或危险建议。

## 10. 推荐接口 DTO

DTO 使用 Java `record`。

建议字段：

```java
public record PersonaSettingsVO(
    String mode,
    Boolean voiceEnabled,
    Boolean autoRead,
    Boolean autoMoveEnabled,
    BigDecimal speechRate,
    String avatarStyle
) {
}
```

```java
public record PersonaOverviewVO(
    PersonaSettingsVO settings,
    String greeting,
    Boolean todayCheckedIn,
    Integer currentStreakDays,
    Integer weekCheckinCount,
    Integer todayTaskCount,
    Integer completedTaskCount,
    Integer overdueTaskCount,
    Integer estimatedStudyMinutes
) {
}
```

返回字段必须是 camelCase。布尔值不能返回 `0/1` 给新接口。

## 11. 测试清单

新增测试：

```text
backend/src/test/java/com/group4/kaoyan/modules/persona/
├── PersonaSettingsServiceTest.java
├── PersonaCheckinServiceTest.java
├── PersonaGreetingServiceTest.java
├── PersonaInstructionServiceTest.java
└── PersonaApiContractTest.java
```

至少覆盖：

1. 没有设置记录时返回温柔模式默认值。
2. 非法模式和非法语速返回 400。
3. 今日打卡第一次新增、第二次更新，不产生两行。
4. 连续三天打卡返回 3。
5. 今天未打卡但昨天连续打卡时不清零。
6. 隔一天未打卡后连续天数重置为 1。
7. 问候语三种模式明显不同。
8. 没有设置记录时 `autoMoveEnabled` 默认返回 `true`。
9. 保存 `autoMoveEnabled=false` 后再次读取仍为 `false`。
10. 非法 `autoMoveEnabled` 类型返回 400。
11. 学生拥有 `persona:view` 和 `persona:update`。
12. 非本人不能读取或修改其他用户打卡。
13. 聊天 Prompt 能正确注入当前模式。

执行：

```powershell
cd backend
mvn test
```

如果只需要运行本模块：

```powershell
mvn -Dtest='com.group4.kaoyan.modules.persona.*Test' test
```

## 12. 五天工作安排

| 日期 | 成员 A 产出 | 验收 |
| --- | --- | --- |
| 第 1 天 | 与 B 冻结 API；提交 DTO、枚举、Controller 骨架、V27/V28 | 前端可读取契约并做 Mock，Flyway 可以执行 |
| 第 2 天 | 完成设置表和设置接口，包含 `autoMoveEnabled` | GET/PUT 设置成功，自动巡游开关刷新后不丢 |
| 第 3 天 | 完成打卡表和今日打卡接口 | 重复打卡不重复建行，连续天数正确 |
| 第 4 天 | 完成 overview、问候语和任务统计 | 页面一次请求拿到全部数字人状态 |
| 第 5 天 | 注入三种模式到 RAG Prompt；补测试；与 B 联调 | 三种模式回答风格不同，后端测试通过 |

## 13. 交接给成员 B

成员 A 完成后，把以下信息发给成员 B：

1. 实际可访问的后端地址和 Swagger 地址。
2. 五个接口的真实请求、响应示例。
3. 默认设置值和模式枚举。
4. 哪些字段可空。
5. 已知错误码和空态。
6. 学生测试账号。
7. 本轮不实现的字段。

成员 B 不应通过猜测字段名对接。任何契约变化必须先同步，再修改前端类型。

## 14. 完成标准

成员 A 的任务完成必须同时满足：

- `V27`、`V28` 在空库和已有 V26 的数据库上都能执行。
- 设置和打卡持久化到 MySQL，刷新和重新登录后仍存在。
- `overview` 不使用前端传来的假任务数。
- `autoMoveEnabled` 默认开启，关闭后刷新和重新登录仍保持关闭。
- 后端不保存高频桌宠坐标，不参与自动巡游动画。
- 当前模式真实影响 AI 答疑。
- 打卡唯一约束防止重复数据。
- 连续天数算法有单元测试。
- 普通学生有权限，未登录返回 401。
- 后端全量测试通过。
- 已向成员 B 提供真实接口示例和测试账号。
