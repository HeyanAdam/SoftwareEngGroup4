# 前端 A：学习计划与导学推荐操作指南

> 适用对象：前端 A  
> 基础 PR 分支：`feat/frontend-insight-foundation`  
> 功能 PR 分支：`feat/frontend-study-plan-coach`  
> 角色定位：前端公共数据/推荐基础 + 学习计划主页面负责人  
> 公共契约：[契约_学习计划推荐通知前后端共同契约.md](./契约_学习计划推荐通知前后端共同契约.md)  
> 合作文档：[前端B_聊天推荐与通知中心.md](./前端B_聊天推荐与通知中心.md)

---

## 1. 你负责什么

你负责学习计划业务主路径，以及前端 B 会复用的推荐基础组件。

必须完成：

1. 学习计划页 `/study-plans`
   - 今日学习概览
   - 今日任务列表
   - 任务完成与取消完成
   - 考试倒计时
   - 本周学习诊断摘要

2. AI 导学推荐基础
   - TypeScript 类型
   - REST API 适配层
   - Mock 数据
   - Pinia Store
   - `RecommendationCard.vue`
   - `RecommendationRail.vue`

3. 学习计划接口接入
   - 获取今日计划
   - 生成今日计划
   - 修改任务状态
   - 查询推荐
   - 接受推荐
   - 忽略推荐
   - 查询本周诊断

4. 前端公共权限常量
   - 增加推荐和通知的四个权限码，方便前端 B 直接使用

5. 前端测试
   - 推荐排序/去重
   - 任务完成后的统计更新
   - API 失败回滚
   - Mock 场景

---

## 2. 你不负责什么

不要做：

- AI 聊天页布局
- 顶部通知铃铛
- 通知中心抽屉
- 通知 Mock 实时事件
- Chat Store
- Chat WebSocket 客户端
- 后端接口
- 数据库迁移
- RBAC 种子

不要修改以下文件：

```text
frontend/src/app/layouts/MainLayout.vue
frontend/src/features/chat/ChatPage.vue
frontend/src/app/stores/chat.ts
frontend/src/features/notification/**
backend/**
```

如果前端 B 需要调整共享推荐组件，由你修改，前端 B 不在自己的分支直接改。

---

## 3. 文件所有权

### 3.1 你创建或修改

```text
frontend/src/features/studyplan/**
frontend/src/features/insight/types.ts
frontend/src/features/insight/utils.ts
frontend/src/features/insight/api/**
frontend/src/features/insight/mock/**
frontend/src/features/insight/components/**
frontend/src/app/stores/insight.ts
frontend/src/shared/constants/permissions.ts
frontend/src/features/studyplan/__tests__/**
frontend/src/features/insight/__tests__/**
```

### 3.2 前端 B 创建或修改

```text
frontend/src/features/notification/**
frontend/src/app/stores/notification.ts
frontend/src/app/layouts/MainLayout.vue
frontend/src/features/chat/ChatPage.vue
frontend/src/features/chat/components/ChatCoachRail.vue
frontend/src/features/notification/__tests__/**
```

### 3.3 共享边界

你提供给前端 B 的稳定接口：

```ts
// RecommendationRail.vue 至少支持
interface RecommendationRailProps {
  items: Recommendation[]
  loading?: boolean
  errorMessage?: string
  contextLabel?: string
  acceptingIds?: number[]
}

// emits
accept(recommendation: Recommendation)
dismiss(recommendation: Recommendation)
retry()
```

前端 B 可以直接使用该组件，不得复制一份新的推荐卡片。

---

## 4. 开始前阅读

按顺序阅读：

1. `docs/00_项目管理/契约_学习计划推荐通知前后端共同契约.md`
2. `frontend/src/features/studyplan/StudyPlanPage.vue`
3. `frontend/src/shared/api/request.ts`
4. `frontend/src/shared/utils/permission.ts`
5. `frontend/src/shared/constants/permissions.ts`
6. `frontend/src/features/file/file.api.ts`
7. `frontend/src/features/file/file.error.ts`（原 `file.mock.ts` 已于 2026-12-19 删除）

你需要理解：

- `get/post/patch` 已经自动解包统一响应。
- 不要新建 axios 实例。
- 接口错误在 API 层统一归一（参考 `file.error.ts`）；项目已移除 Mock 层。
- 组件不直接写 Mock 分支。
- 当前用户身份由后端 Token 决定，前端不传 `userId`。

---

## 5. GitHub 操作

### 5.1 查看当前状态

```powershell
git status
git branch --show-current
git remote -v
```

不要在有未知本地修改时直接切换或覆盖。

### 5.2 PR 1：创建基础分支

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c feat/frontend-insight-foundation
git push -u origin feat/frontend-insight-foundation
```

这个 PR 只做公共基础，不要顺手把整个学习计划页塞进来。

基础 PR 内容：

```text
四个前端权限常量
frontend/src/features/insight/types.ts
API 路径常量
Mock 返回类型和最小数据
RecommendationCard.vue
RecommendationRail.vue
Insight Store 的方法声明或最小可运行骨架
```

```powershell
git add frontend/src/shared/constants/permissions.ts
git add frontend/src/features/insight/types.ts
git add frontend/src/features/insight/api
git add frontend/src/features/insight/mock
git add frontend/src/features/insight/components
git add frontend/src/app/stores/insight.ts
git commit -m "feat(frontend): 增加导学推荐基础契约"
git push
```

创建基础 PR：

```powershell
gh pr create --base main --head feat/frontend-insight-foundation --title "feat(frontend): 导学推荐基础"
```

基础 PR 至少通过：

```powershell
npm run test
npm run build
```

基础 PR 合并后，在群里通知前端 B：

> `feat/frontend-insight-foundation` 已合并，推荐组件、类型和权限常量已经在最新 main。请更新 main 后再拉 `feat/frontend-chat-notification`。

### 5.3 PR 2：从基础版 main 创建功能分支

等基础 PR 真正合并后：

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c feat/frontend-study-plan-coach
git push -u origin feat/frontend-study-plan-coach
```

现在才实现完整学习计划页、任务交互和周报 UI。

### 5.4 与 main 同步

```powershell
git fetch origin
git switch feat/frontend-study-plan-coach
git rebase origin/main
```

发生冲突：

1. 先运行 `git status`。
2. 只处理自己的文件。
3. `npm run build`。
4. `git add <文件>`。
5. `git rebase --continue`。

无法判断时：

```powershell
git rebase --abort
```

找冲突文件原作者。

### 5.5 创建功能 PR

```powershell
gh pr create --base main --head feat/frontend-study-plan-coach --title "feat(frontend): 学习计划与导学推荐"
```

也可以到 GitHub 点击 `Compare & pull request`。

功能 PR 可以在后端尚未全部完成时先创建 Draft，但最终合并前要同步最新 `main`。

---

## 6. 本地开发

```powershell
cd frontend
npm install
npm run dev
```

打开：

```text
http://localhost:5173/study-plans
```

建议 Mock 开关：

```js
localStorage.setItem('kaoyan.insight.mock', 'on')
location.reload()
```

关闭：

```js
localStorage.removeItem('kaoyan.insight.mock')
location.reload()
```

Mock 只允许在开发环境或显式开关下生效。

---

## 7. 第一步：更新权限常量

修改：

```text
frontend/src/shared/constants/permissions.ts
```

新增：

```ts
RECOMMENDATION_VIEW: 'recommendation:view',
RECOMMENDATION_UPDATE: 'recommendation:update',
NOTIFICATION_VIEW: 'notification:view',
NOTIFICATION_UPDATE: 'notification:update',
```

注释中的“20 条权限码”同步改为“24 条”。

前端 B 会直接 import 这些常量，所以该文件由你统一维护。

---

## 8. 第二步：定义类型

创建：

```text
frontend/src/features/studyplan/types.ts
frontend/src/features/insight/types.ts
```

必须逐字段对齐契约。

### 8.1 任务状态

```ts
export type StudyTaskStatus =
  | 'TODO'
  | 'IN_PROGRESS'
  | 'COMPLETED'
  | 'CANCELLED'
```

注意：

- `OVERDUE` 不是任务状态。
- 逾期使用 `overdue: boolean`。

### 8.2 任务

```ts
export interface StudyTask {
  id: number
  title: string
  subject: string
  knowledgePoint: string | null
  estimatedMinutes: number
  dueAt: string | null
  status: StudyTaskStatus
  overdue: boolean
  priority: number
  version: number
}
```

### 8.3 今日计划

包含：

- `planId`
- `planDate`
- `title`
- `examDate`
- `daysUntilExam`
- `summary`
- `tasks`

### 8.4 推荐

包含：

- `scene`
- `type`
- `title`
- `reason`
- `actionType`
- `actionLabel`
- `actionPath`
- `score`
- `estimatedMinutes`
- `subject`
- `knowledgePoint`
- `status`
- `createdAt`
- `expiresAt`

不要用 `any` 临时绕过字段问题。

---

## 9. 第三步：API 适配层

创建：

```text
frontend/src/features/studyplan/api/studyplan.api.ts
frontend/src/features/insight/api/insight.api.ts
```

### 9.1 学习计划

```ts
fetchTodayPlan(): Promise<TodayStudyPlan>
generateTodayPlan(): Promise<TodayStudyPlan>
updateTaskStatus(taskId, status, expectedVersion): Promise<StudyTask>
fetchWeeklyReport(): Promise<WeeklyStudyReportSummary>
```

路径：

```text
/study-plans/today
/study-plans/today/generate
/study-tasks/{id}
/study-reports/weekly/current
```

任务更新使用：

```ts
patch<StudyTask>(`/study-tasks/${taskId}`, {
  status,
  expectedVersion,
})
```

### 9.2 推荐

```ts
fetchRecommendations(query): Promise<RecommendationList>
acceptRecommendation(id, targetDate, idempotencyKey): Promise<AcceptRecommendationResult>
dismissRecommendation(id): Promise<DismissRecommendationResult>
```

接受推荐必须带：

```text
Idempotency-Key
```

可以使用公共：

```ts
createIdempotencyKey()
```

并通过 config 传 header：

```ts
post(url, body, {
  headers: { 'Idempotency-Key': idempotencyKey },
})
```

### 9.3 建议 API 路径常量

```ts
export const STUDY_PLAN_PATHS = {
  today: '/study-plans/today',
  generateToday: '/study-plans/today/generate',
  task: (id: number) => `/study-tasks/${id}`,
  weeklyReport: '/study-reports/weekly/current',
} as const

export const INSIGHT_PATHS = {
  recommendations: '/recommendations',
  accept: (id: number) => `/recommendations/${id}/accept`,
  dismiss: (id: number) => `/recommendations/${id}/dismiss`,
} as const
```

---

## 10. 第四步：Mock 数据

创建：

```text
frontend/src/features/studyplan/mock/studyplan.mock.ts
frontend/src/features/insight/mock/insight.mock.ts
```

场景：

```text
normal
empty
loading
error
```

Mock 必须使用契约 JSON 形状。

至少准备：

- 4 个今日任务
- 2 个已完成任务
- 1 个逾期任务
- 3 条推荐
- 1 份周报
- 1 份未生成周报

API 层判断 Mock：

```ts
function isInsightMockEnabled(): boolean {
  return (
    import.meta.env.DEV
    && localStorage.getItem('kaoyan.insight.mock') === 'on'
  )
}
```

不要在 `StudyPlanPage.vue` 里写：

```ts
if (mock) tasks = [...]
```

---

## 11. 第五步：Pinia Store

创建：

```text
frontend/src/app/stores/insight.ts
```

推荐状态：

```ts
interface InsightState {
  todayPlan: TodayStudyPlan | null
  weeklyReport: WeeklyStudyReportSummary | null
  recommendations: Recommendation[]
  loadingPlan: boolean
  loadingRecommendations: boolean
  loadingWeeklyReport: boolean
  submittingTaskIds: number[]
  acceptingRecommendationIds: number[]
  errorMessage: string
  dataMode: 'mock' | 'api'
}
```

Action：

```text
loadTodayStudy()
generateTodayStudy()
updateTaskStatus(taskId, status)
loadRecommendations(scene, context)
acceptRecommendation(id)
dismissRecommendation(id)
loadWeeklyReport()
reset()
```

接受推荐后：

1. 用响应 task 插入当前 tasks 或重新加载今日计划。
2. 把推荐状态改为 `ACCEPTED`。
3. 提示“已加入今日任务”。
4. 防止重复提交。

---

## 12. 第六步：推荐组件

创建：

```text
frontend/src/features/insight/components/RecommendationCard.vue
frontend/src/features/insight/components/RecommendationRail.vue
```

### 12.1 RecommendationCard

Props：

```ts
interface Props {
  item: Recommendation
  accepting?: boolean
  disabled?: boolean
}
```

Emits：

```ts
'accept'
'dismiss'
'open'
```

显示：

- 来源标签
- 标题
- 推荐理由
- 学科/知识点
- 预计时长
- 主按钮 `actionLabel`
- 次按钮“暂不需要”

不要显示内部 `score`，但可以用于排序。

### 12.2 RecommendationRail

Props：

```ts
interface Props {
  items: Recommendation[]
  loading?: boolean
  errorMessage?: string
  contextLabel?: string
  acceptingIds?: number[]
}
```

状态：

- loading：骨架屏
- empty：根据目标和基础水平给冷启动文案
- error：错误提示和重试
- normal：最多 3 条

该组件同时供前端 B 在聊天页使用。

---

## 13. 第七步：学习计划页面

修改：

```text
frontend/src/features/studyplan/StudyPlanPage.vue
```

建议子组件：

```text
components/ExamCountdown.vue
components/TodayStudySummary.vue
components/TodayTaskList.vue
components/StudyTaskItem.vue
components/WeeklyDiagnosisCard.vue
```

### 13.1 加载顺序

```text
页面挂载
  → loadTodayStudy
  → loadRecommendations(TODAY, NONE)
  → loadWeeklyReport
```

推荐或周报失败不能阻塞任务列表。

### 13.2 空计划

条件：

```ts
todayPlan.planId === 0 && todayPlan.tasks.length === 0
```

显示：

- “还没有今日学习计划”
- “生成学习计划”按钮

按钮调用 `generateTodayStudy()`。

### 13.3 错误计划

没有有效备考目标时，后端返回：

```text
400 + 10000
```

页面提示：

```text
请先填写备考目标后再生成学习计划
```

### 13.4 任务完成

流程：

```text
点击状态
  → taskId 加入 submittingTaskIds
  → 乐观更新
  → PATCH status + expectedVersion
      → 200：使用响应替换
      → 409：提示并重新加载
      → 其他：回滚
```

禁止连续点击产生重复 PATCH。

### 13.5 推荐接受

```text
推荐 id 进入 accepting
  → accept API
  → 成功：推荐状态 ACCEPTED，加入任务
  → 失败：恢复按钮
```

### 13.6 周报

`reportId === null`：

```text
本周报告尚未生成
```

不要显示 0% 大图或空错误页。

---

## 14. 第八步：响应式

至少检查：

```text
1440px
1024px
768px
375px
```

规则：

- `> 1200px`：任务主区和推荐栏并排。
- `900～1200px`：推荐栏缩窄。
- `< 900px`：推荐栏移到任务列表下方。
- `< 600px`：概览卡纵向、任务行折行。

确保：

- 无横向滚动
- 推荐卡按钮不溢出
- 长任务标题不撑破布局
- loading/empty 不闪烁

---

## 15. 第九步：测试

创建测试：

```text
frontend/src/features/insight/__tests__/recommendation.spec.ts
frontend/src/features/studyplan/__tests__/studyplan.spec.ts
```

至少测试：

- 推荐最多 3 条
- 推荐按来源顺序或 score 排序
- 相同 id 去重
- 任务完成数重新计算
- 409 后不保留错误版本
- 接受推荐幂等键只生成一次
- Mock 空数据、错误数据

运行：

```powershell
npm run test
npm run build
```

---

## 16. 交给前端 B

基础 PR 合并后，需要明确告诉前端 B：

- `RecommendationRail` 的 props
- emits
- 推荐 Store 是否共享
- 推荐类型路径
- Mock 开关
- 分支名

聊天页接入示例：

```vue
<RecommendationRail
  :items="recommendations"
  :loading="loading"
  context-label="根据本次答疑实时生成"
  @accept="handleAccept"
  @dismiss="handleDismiss"
/>
```

如果前端 B 发现组件能力不足：

- 在群里说明需要新增的 props/emits。
- 由你修改共享组件。
- 前端 B 不复制组件。

---

## 17. 提交与 PR

### 17.1 基础 PR

分支：

```text
feat/frontend-insight-foundation
```

建议提交：

```text
feat(frontend): 增加推荐权限与类型契约
feat(frontend): 增加共享导学推荐组件骨架
```

基础 PR 模板：

```markdown
## 本次修改

- 前端推荐和通知权限常量
- 推荐 TypeScript 类型
- API 路径与 Mock 骨架
- RecommendationCard/RecommendationRail
- Insight Store 最小接口

## 范围

- [x] 只提交前端公共基础
- [ ] 未实现完整学习计划页
- [ ] 未修改聊天、通知和后端

## 验证

- [ ] npm run test
- [ ] npm run build
```

### 17.2 功能 PR

基础 PR 合并后，从最新 `main` 创建：

```text
feat/frontend-study-plan-coach
```

建议提交：

```text
feat(frontend): 实现学习计划今日任务页面
feat(frontend): 接入任务状态与推荐接口
test(frontend): 补充学习计划与推荐测试
```

检查：

```powershell
git status
git diff --stat
git diff -- frontend
```

不要 `git add .`。

功能 PR 说明：

```markdown
## 修改

- 学习计划页
- 任务状态与推荐接口
- 周报 UI

## 范围

- [x] 只修改 frontend 中前端 A 所属文件
- [ ] 未修改 chat/MainLayout/notification
- [ ] 未修改 backend

## 验证

- [ ] npm run test
- [ ] npm run build
- [ ] 1440/768/375 截图
- [ ] Mock normal/empty/error

## 给前端 B

共享组件路径：
前端 B 接入说明：
```

---

## 18. 完成标准

- [ ] 权限常量新增 4 个
- [ ] 学习计划类型和推荐类型与契约一致
- [ ] Mock 只存在 API 层
- [ ] 学习计划页不再是占位页
- [ ] 今日概览和任务列表完整
- [ ] 任务状态更新有版本冲突处理
- [ ] 推荐最多 3 条
- [ ] 接受推荐幂等
- [ ] 周报空状态完整
- [ ] 共享 RecommendationRail 可供前端 B 使用
- [ ] `npm run test` 通过
- [ ] `npm run build` 通过
- [ ] 已生成三种宽度截图
- [ ] PR 已邀请前端 B Review

---

## 19. 第一条执行消息

> 你负责前端 A，需要提交两个 PR。第一个从最新 `main` 创建 `feat/frontend-insight-foundation`，只交权限常量、推荐类型/API/Mock 骨架、共享推荐组件和 Insight Store 骨架，合并后通知前端 B。第二个 `git switch main && git pull` 后创建 `feat/frontend-study-plan-coach`，实现完整学习计划页、任务交互、周报和推荐接入。不要修改聊天页、MainLayout、通知目录或后端。两个 PR 都要跑 `npm run test` 和 `npm run build`。
