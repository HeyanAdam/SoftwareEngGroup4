# 契约增补：今日页 DTO 冻结与公共底座 V1.1

> 维护人：组长
> 生效时间：D1（2026-12-15）
> 上游文档：《契约_今日页与三条业务线_V1.0》《团队执行契约》《组长_执行操作手册》
> 本文档做四件事：**冻结 DTO**、**裁定文档之间打架的地方**、**记录 D1 公共底座交付了什么**、**保证同一口径同步回 V1.0 与六人手册**。
> 冻结之后：新增字段可以（必须登记在本文件第 3 节），改字段名/类型/删除字段必须走《团队执行契约》第 10 节契约变更流程。

---

## 1. 这次裁定的四个冲突

D1 对文档时发现四处互相矛盾，按《团队执行契约》第 2 节优先级 + 组长当天裁定权处理，结论如下。**四件事都以本文档为准，并已同步到 V1.0 和六人执行手册**；本表保留为裁定记录。

| # | 冲突 | 裁定 | 理由 |
|---|---|---|---|
| 1 | 契约 §7 写「一个 `V30__today_and_three_modules.sql` 全包」，执行契约 §6 又拆成 V30～V35 | **按执行契约 §6 拆分**：V30/V35 组长、V31 丙、V32/V33 丁、V34 戊；另加 **V36 组长**（统一测试账号 + 今日页 seed） | 一个文件五个人改，冲突比写得快更费时间；且 V30 必须先于 V31/V34 合并（乙、丙都依赖这四列） |
| 2 | 契约 §2 写时间「不带 Z」；执行契约 §5.3 写新接口「统一带 `+08:00`」 | **新接口一律 ISO-8601 带时区**，如 `2026-12-15T20:00:00+08:00`；纯日期 `yyyy-MM-dd` | 现有 `/study-plans/today`、`/notifications` 已经带时区，前端不能同时解析两种格式；契约 §2 原句是「不带 Z」，带 `+08:00` 并不违反它 |
| 3 | 契约 §8 写权限种子文件名 `V31__seed_today_and_modules_permissions.sql` | **改为 `V35__today_module_permissions.sql`**（V31 已被丙的模考占用） | 版本号唯一性 |
| 4 | 契约 §8 写「ADMIN 角色」 | 仓库里没有 `ADMIN` 角色：V6 已把它迁移成 **`SYSTEM_ADMIN`**，内容运营是 `CONTENT_OPERATOR` | 以 `RoleConstants.BUILTIN_ROLES` 为准，按角色码授权，不按名字 |

---

## 2. 迁移分配（D1 后的最终版）

| 版本 | 文件 | 所有者 | 内容 | 状态 |
|---|---|---|---|---|
| V30 | `V30__attempt_review_extensions.sql` | 组长 | `question_attempt` 加 `source` / `source_ref_id` / `mastered` / `last_wrong_at` + 错题索引 + 旧数据回填 | **本 PR 已交付** |
| V31 | `V31__mock_exam.sql` | 丙 | `mock_paper`、`mock_paper_question` + 模考 seed | 待丙 |
| V32 | `V32__school_selection.sql` | 丁 | `school`、`school_major`、`school_admission_stat` + 院校 seed | 待丁 |
| V33 | `V33__kaoyan_calendar_and_notice.sql` | 丁 | `kaoyan_calendar`、`kaoyan_notice` + 日历 seed | 待丁 |
| V34 | `V34__interview_training.sql` | 戊 | `interview_question` / `session` / `report` + 复试题 seed | 待戊 |
| V35 | `V35__today_module_permissions.sql` | 组长 | 10 条权限码 + STUDENT 8 条 + SYSTEM_ADMIN 2 条，幂等 | **本 PR 已交付** |
| V36 | `V36__seed_today_demo.sql` | 组长 | 统一测试账号 + 今日计划/任务/薄弱点/错题/推荐/通知/答疑 seed，幂等 | **本 PR 已交付** |

规则复述：不改历史迁移；不抢版本号（要新版本先找组长要号）；种子必须可重复执行。

---

## 3. `GET /api/v1/today/overview` DTO 冻结

所有者：乙（后端）/ 甲（前端）。本接口**只做组合**，不写新业务逻辑（契约 §5.1）。

### 3.1 顶层字段

| 字段 | 类型 | 空值 | 复用来源 | 子查询失败时 |
|---|---|---|---|---|
| `serverTime` | string（带时区） | 否 | 服务端时间 | — |
| `user` | object | **只有这里失败才 401/500** | `AuthService` / `user_profile` / `user_study_goal` | 不降级 |
| `countdown` | object \| null | 允许 null | `StudyPlanService`（已返回 `examDate`、`daysUntilExam`）+ 丁的 `kaoyan_calendar` | `null` + `degraded` |
| `persona` | object \| null | 允许 null | `PersonaController /overview` | `null` + `degraded` |
| `todayPlan` | object \| null | 允许 null（今天还没生成计划） | `StudyPlanService`、`GET /study-plans/today` | `null` + `degraded` |
| `weakKnowledgePoints` | array | 空数组 `[]` | `user_knowledge_state`（乙新增查询） | `[]` + `degraded` |
| `reviewQuestions` | array | 空数组 `[]` | `question_attempt` + `question`（乙新增查询） | `[]` + `degraded` |
| `recommendations` | array | 空数组 `[]` | `RecommendationService` | `[]` + `degraded` |
| `recentChat` | object \| null | 允许 null | `ChatService`、`GET /conversations` | `null` + `degraded` |
| `notices` | array | 空数组 `[]` | **丁**通过 `TodayNoticeSource` 提供 | `[]` + `degraded` |
| `badges` | object | 否（全 0 也要返回） | 通知未读数 + 任务统计 | 失败则各项 `0` + `degraded` |
| `degraded` | string[] | 空数组 `[]` | 聚合层 | — |

### 3.2 子对象字段（逐字冻结）

```text
user:       userId:number, nickname:string, targetSchool: object|null
targetSchool: schoolMajorId:number|null, schoolName:string|null, majorName:string|null, examSubjects:string|null  // "101|201|301|408"

countdown:  examDate: "yyyy-MM-dd"|null, daysUntilExam:number|null, nearestMilestone: object|null
nearestMilestone: id:number, stage:string, title:string, date:"yyyy-MM-dd", daysLeft:number

persona:    mode:string, greeting:string, mood:string, speak:boolean

todayPlan:  planId:number, planDate:"yyyy-MM-dd", title:string,
            summary: { completedTasks:number, totalTasks:number, studyMinutes:number, streakDays:number },
            tasks: Task[]
Task:       id:number, title:string, subject:string, estimatedMinutes:number,
            status:"TODO"|"IN_PROGRESS"|"COMPLETED"|"CANCELLED", overdue:boolean, priority:number, version:number,
            knowledgePointId:number|null, questionId:number|null, sourceType:string|null,
            deepLink: DeepLink|null

weakKnowledgePoints[]: knowledgePointId:number, name:string, subject:string,
            masteryScore:number(0~1, 两位小数), weaknessLabel:string, wrongCount7d:number,
            lastEventAt:string(带时区)|null, deepLink:DeepLink

reviewQuestions[]: questionId:number, stemPreview:string(≤80 字), knowledgePointId:number|null,
            difficulty:"EASY"|"MEDIUM"|"HARD", lastWrongAt:string(带时区), deepLink:DeepLink

recommendations[]: id:number, type:string, title:string, reason:string, reasonTags:string[],
            score:number(0~1, 两位小数), estimatedMinutes:number,
            knowledgePointId:number|null, questionId:number|null, deepLink:DeepLink|null

recentChat: conversationId:number, lastMessagePreview:string(≤50 字), updatedAt:string(带时区), deepLink:DeepLink|null

notices[]:  id:number, category:"CALENDAR"|"NOTICE", title:string, date:"yyyy-MM-dd", daysLeft:number

badges:     unreadNotifications:number, dueToday:number, overdue:number
```

### 3.3 空值与格式（前端按这个写，不再逐页问后端）

1. **列表空就是 `[]`，不是 `null`，也不是 `""`**；对象没数据才是 `null`；字符串字段没值给 `null`，绝不返回字符串 `"null"`。
2. 时间带时区（`+08:00`），日期 `yyyy-MM-dd`；分数保留两位小数（`0.32`、`0.86`）。
3. `status` / `difficulty` 用大写枚举，前端不得按中文文案判断。
4. `degraded` 里放的是**顶层字段名**（如 `"notices"`），前端据此显示「这块暂时没加载出来」，不整页报错。
5. 所有跳转只用 `deepLink`，`action_path` 等旧字段保留但**前端不得作为跳转依据**（契约 §1.2）。
6. `userId` 一律后端从 Sa-Token 取；请求体带 `userId` 属于缺陷（执行契约 §5.4）。

### 3.4 缓存

- Key `today:overview:{userId}`，TTL 60 秒（契约 §5.4）。
- 失效点：任务状态变更、交卷、采纳/忽略推荐、计划重生成、通知已读（badges 变化）。
- 统一出口：由乙提供 `TodayCacheEvictor.evict(userId)` 之类的单一入口，其他模块只调它，不各自拼 Key。

---

## 4. deepLink：前端唯一出口

实现：`frontend/src/shared/deeplink.ts`（负责人：组长，合同 §4.1）。单测：`frontend/src/shared/__tests__/deeplink.spec.ts`（31 条）。

| type | id 含义 | 合法 path 形态 |
|---|---|---|
| `KNOWLEDGE_POINT` | knowledgePointId | `/learn/qa?kp={id}`（允许带 `&c={conversationId}`） |
| `QUESTION` | questionId | `/practice/question/{id}` |
| `DOCUMENT` | documentId | `/learn/docs?doc={id}` |
| `TASK` | taskId | `/today?task={id}` |
| `SCHOOL` | schoolMajorId | `/report/schools/{id}` |
| `INTERVIEW` | sessionId | `/practice/interview/{id}` |

校验规则（`resolveDeepLink` 逐条实现，任何一条不过就回 `/today`）：

1. `type` 必须是六种之一，`id` 必须是正整数；
2. `path` 必须以单个 `/` 开头（挡掉 `http(s)://`、`//evil.com`、`javascript:`、相对路径）；
3. `path` 不能含反斜杠、空白、控制字符、`..`，长度 ≤ 512；
4. `path` 必须命中该 type 的固定前缀；
5. **路径里的 ID 必须等于 `id`**——防止后端拼错导致「点 A 题跳到 B 题」；
6. 查询参数同名出现多次视为不确定，直接回 `/today`。

用法约定：

```ts
// 组件里唯一写法
router.push(resolveDeepLink(task.deepLink))
// 禁止：router.push(`/learn/qa?kp=${id}`)
```

`deepLink` 允许为 `null`（纯展示卡片），此时 `resolveDeepLink(null)` 返回 `/today`，按钮应禁用而不是跳到空白页。

---

## 5. 权限码与角色授权（V35）

代码唯一来源：`PermissionConstants.CATALOG`（现 36 条）。数据库：`V35`。前端常量：`frontend/src/shared/constants/permissions.ts`。**三处必须逐字一致**，改一处不改另两处视为缺陷。

| 权限码 | 中文名 | STUDENT | SYSTEM_ADMIN | 说明 |
|---|---|---|---|---|
| `today:view` | 查看今日页 | ✅ | ✅ | 登录默认落地 `/today` 的判定依据 |
| `knowledge-state:view` | 查看知识点掌握度 | ✅ | ✅ | 报告页雷达图、今日页薄弱点 |
| `mock:view` | 查看模拟卷 | ✅ | ✅ | 丙 |
| `mock:create` | 生成并提交模拟卷 | ✅ | ✅ | 丙 |
| `interview:view` | 查看复试训练 | ✅ | ✅ | 戊 |
| `interview:create` | 创建复试会话 | ✅ | ✅ | 戊 |
| `school:view` | 查看院校与分数线 | ✅ | ✅ | 丁 |
| `notice:view` | 查看政策资讯 | ✅ | ✅ | 丁 |
| `school:manage` | 维护院校数据 | ❌ | ✅ | 丁（后台） |
| `notice:publish` | 发布政策资讯 | ❌ | ✅ | 丁（后台） |

- STUDENT 共 21 条（原 13 + 新 8），SYSTEM_ADMIN 仍由启动器按 `CATALOG` 全量补齐。
- 幂等写法：权限字典用 `INSERT ... AS seed ON DUPLICATE KEY UPDATE`，角色绑定用 `INSERT IGNORE ... SELECT`，重复执行不涨行数（验证记录见第 8 节）。
- `RbacInitializer` 只补字典和 SYSTEM_ADMIN，**不会给已存在的 STUDENT 补授权**，所以学生侧只能靠 V35 落库；`RoleConstants.STUDENT.defaultPermissions` 同步加这 8 条，保证新库/老库一致。
- 越权红线（D7 必测）：STUDENT 调 `/api/v1/admin/**` 必须 403；学生 A 读学生 B 的错题/会话必须 403 或空。

---

## 6. 跨模块 Port：`TodayNoticeSource`

位置：`backend/src/main/java/com/group4/kaoyan/modules/today/port/`

```java
public interface TodayNoticeSource {
    List<TodayNoticeItem> loadForToday(Long userId);
}
```

| 角色 | 谁做 | 约定 |
|---|---|---|
| 定义 | 组长（D1） | 接口 + `TodayNoticeItem`（id / category / title / date / daysLeft）随 DTO 冻结 |
| 消费 | 乙 | 聚合服务注入 `List<TodayNoticeSource>`，合并后填 `notices`，**不依赖丁的内部 Service** |
| 实现 | 丁 | 在自己的模块写 `@Component` 实现，不改乙的聚合 Service |
| 默认 | 组长 | `NoopTodayNoticeSource` 返回空列表，丁未合入时今日页是 `notices: []`，不 500 |

实现约束：只读、只查本人、最多 5 条、按日期升序、不返回 `null`；异常由聚合层兜到 `degraded`。

---

## 7. 统一测试账号与 seed（V36）

**账号：`student_demo` / `student123`**（BCrypt 入库；只绑 STUDENT，没有任何 `admin:*`，专门用来验 403）。

| 手册 4.8 要求 | V36 现状 | 数据 |
|---|---|---|
| 一名有完整权限的学生 | ✅ | `student_demo` + STUDENT 角色，共 21 条学生权限（含 V35 新增的 8 条） |
| 目标院校与考试日期 | ✅（文字字段） | 电子科技大学 / 计算机科学与技术 / `2027-12-25`（倒计时 375 天，正好对上契约示例） |
| 今日至少 4 个任务 | ✅ | 4 条，1 COMPLETED + 3 TODO，其中 2 条带 `question_id` |
| 3 个薄弱知识点 | ✅ | 级数的敛散性 0.32 / 数据结构基础 0.45 / 栈与队列 0.28 |
| 2 道未掌握错题 | ✅ | `Q_DS_STACKQUEUE_001/002`，`correct=0`、`mastered=0`、带 `last_wrong_at` |
| 1 条 ACTIVE 推荐 | ✅ | 「同类题强化：栈和队列」，`score=0.86`，指向 `Q_DS_STACKQUEUE_003` |
| 1 条未读通知 | ✅ | 「预报名开始」，`is_read=0` |
| 1 条最近答疑 | ✅ | 会话「级数为什么是条件收敛」+ 1 条 user 消息 |
| 至少一场模考数据 | ⏳ 依赖 V31 | 丙在 `V31__mock_exam.sql` 里补（`mock_paper` 一条 SCORED + 5 题） |
| 一题院校对比所需数据 | ⏳ 依赖 V32 | 丁补 2 所院校 + 3 年 `school_admission_stat` |
| 一条复试分析报告 | ⏳ 依赖 V34 | 戊补一条 FINISHED 会话 + `interview_report` |

**seed 交接约定**：三个人各自在自己的迁移里按同一 `user_id`（`student_demo`）插数据，用 `INSERT IGNORE` / `NOT EXISTS` 守卫；不要新建第二个演示账号。这样 D2 结束前「登录 → 今日页」不空，D7 联调时模考/择校/复试也有数据。

目标院校目前只能写 `user_study_goal.target_school_name`（院校表在 V32）；丁建完表后把 `target_school_id` 回填到同一个 `user_study_goal` 记录即可，**不要新建目标记录**（唯一键是 `user_id + exam_year`）。

---

## 8. 迁移验证记录（D1）

环境：临时 MySQL 8.0.43（`--initialize-insecure` 全新数据目录，端口 3399，`sql_mode` 保持默认严格模式），空库逐个执行 `V1`～`V36`。

```text
迁移总数=32  失败=0
建表数=40
sys_permission=33  sys_role_permission=46  knowledge_point=3  question=5
student_demo: 今日任务=4(1 COMPLETED)  知识点状态=3  错题(去重)=2  ACTIVE 推荐=1  未读通知=1
```

V30 专项（先插旧数据再迁移）：

```text
迁移前 question_attempt 新列数=0
迁移后旧记录：source=PRACTICE  mastered=0  last_wrong_at=2026-12-01 10:05:00（= submitted_at）
答对的历史记录：last_wrong_at=NULL
迁移后仍可用旧写法 INSERT（不带新列）→ 落默认值 PRACTICE / 0 / NULL
EXPLAIN 错题查询 → key=idx_attempt_user_wrong
```

V35 幂等：连续执行 3 次，`sys_permission` 33、`sys_role_permission` 46、新权限绑定 10，行数不变。
V36 幂等：连续执行 2 次，任务仍 4 条、状态 3 条、错题 2 条、推荐 1 条、通知 1 条、会话 1 条。

---

## 9. D1 开工清单（可直接发群里）

```text
契约已冻结，补充文件：docs/00_项目管理/契约_今日页DTO冻结与公共底座_V1.1.md

迁移版本：V30/V35/V36=组长，V31=丙，V32/V33=丁，V34=戊，不许抢号。
公共扩展：question_attempt 已加 source/source_ref_id/mastered/last_wrong_at（V30），乙丙可以直接用。

路由、MainLayout、access 只由甲修改；/today 是默认落地页。
乙实现 /today/overview 聚合；丁实现 TodayNoticeSource（接口已在 modules/today/port）。
deepLink 唯一出口：frontend/src/shared/deeplink.ts，禁止在页面拼路径。
新接口：时间带 +08:00，日期 yyyy-MM-dd，分页 items+total、page 从 1，空列表 []。

测试账号 student_demo / student123，数据已由 V36 落库。
每人先做两小时能力盘点，再开始编码。分支名和 PR 模板见执行契约第 7 节。
```

---

## 10. 遗留与交接（本 PR 之外）

| 项 | 归属 | 说明 |
|---|---|---|
| `/today` 路由、重定向、侧栏 | 甲 | 本 PR 不动 `router/index.ts`、`access.ts`、`MainLayout.vue` |
| `/today/overview` 控制器与聚合 | 乙 | 按第 3 节 DTO 实现，注入 `List<TodayNoticeSource>` |
| 模考/院校/复试 seed | 丙/丁/戊 | 见第 7 节表格，各自迁移内补 |
| 前端 Mock 关闭检查 | 组长（D7） | 本 PR 未触碰任何 `*.mock.ts` |
| 统一 mock 开关 | 甲 | 契约 §1.3，D7 前完成 |

---

## 11. 变更记录

| 版本 | 日期 | 变更 | 人 |
|---|---|---|---|
| V1.1 | 2026-12-15 | D1 公共底座：迁移拆分（V30/V35/V36）、DTO 冻结、deepLink 白名单、10 条权限码、`TodayNoticeSource`、统一测试账号 | 组长 |
