# 成员 E：AI 答疑侧实时推荐前端完整实现指南

> 角色：实时推荐前端负责人
>
> 个人分支：`feat/realtime-recommendation-ui`
>
> 分支基线：`integration/realtime-recommendation`
>
> 必读契约：[实时推荐共同契约与集成分支](./实时推荐_00_共同契约与集成分支.md)

---

## 1. 你负责的完整部分

你负责 AI 答疑页右侧实时推荐的全部前端体验：

1. 推荐类型和 API。
2. 回答完成后的推荐触发。
3. 推荐栏视觉。
4. 推荐卡状态机。
5. 一键加入今日计划。
6. 学习计划 Store 联动。
7. WebSocket 推荐更新。
8. 跨标签页学习计划更新。
9. 题目预览。
10. 答题弹窗。
11. 提交结果和解析。
12. 埋点上报。
13. 加载、空、失败和权限状态。
14. 移动端抽屉。
15. Mock、测试、构建和截图验收。

---

## 2. 开工条件

- 知识库和题库真实 API 已合入集成分支。
- D 已提供推荐、采纳和答题接口样例。
- 现有推荐权限和共享 Store 可用。
- 页面先使用 Mock，不得等后端全部完成后才开发。

创建分支：

```powershell
git fetch origin
git switch integration/realtime-recommendation
git pull --ff-only origin integration/realtime-recommendation
git switch -c feat/realtime-recommendation-ui
```

---

## 3. 页面位置

实时推荐固定在 AI 答疑右侧：

```text
会话列表 | AI 答疑 | AI 接着学
```

桌面：

- `>=1180px`：右侧固定 320px。
- `900～1180px`：右栏 280px。
- `<900px`：顶部“AI 建议”按钮，打开右侧抽屉。

不要放进 AI 消息气泡。

推荐组件：

```text
ChatCoachRail.vue
RecommendationSpotlightCard.vue
RecommendationSecondaryCard.vue
QuestionPreviewDialog.vue
QuestionPracticeDialog.vue
CoachEmptyState.vue
CoachSkeleton.vue
```

共享组件可以复用，但不要复制出多份推荐卡。

---

## 4. 视觉设计

推荐栏目标是“轻、聚焦、像助教主动递来下一步”，不是后台数据面板。

### 4.1 头部

```text
✦ AI 接着学
基于刚才关于「全概率公式」的提问
```

右侧可放“换一批”，但首版最多 1～3 条推荐，换一批不是必须。

### 4.2 主推荐卡

```text
┌──────────────────────────────────┐
│ 巩固练习                  8 分钟  │
│                                  │
│ 完备事件组判断                    │
│ 全概率公式 · 条件辨析 · 基础       │
│                                  │
│ 为什么推荐                        │
│ 你最近两次提问都在确认分类条件，   │
│ 先用一道判断题确认是否理解。       │
│                                  │
│ 建议今天 21:30 前完成             │
│ [加入今日计划]       [暂不需要]    │
└──────────────────────────────────┘
```

样式要求：

- 浅色背景。
- 使用主题蓝和绿色渐变边。
- 16px 圆角。
- 卡片 hover 上浮不超过 2px。
- 主标题清晰，推荐理由最多 3 行。
- 标签采用小号胶囊。
- 主按钮只能有一个。

加入后：

```text
✓ 已加入今日计划
今晚 21:00 提醒
[开始练习] [查看学习计划]
```

### 4.3 次要推荐

只显示摘要，可折叠：

```text
[知识补充] 全概率公式的使用条件
[稍后复习]
```

推荐超过 1 条时默认折叠，不把右侧栏堆满。

### 4.4 动画

- 回答完成后，推荐栏淡入并上滑 8px。
- “加入”成功后，卡片淡变绿，不进行大幅跳动。
- 忽略后 160ms 淡出。
- `prefers-reduced-motion` 下取消动画。

---

## 5. 状态机

推荐卡：

```text
LOADING
READY
ACCEPTING
ACCEPTED
STARTING_EXERCISE
PRACTICING
RESULT_CORRECT
RESULT_WRONG
DISMISSING
DISMISSED
ERROR
EXPIRED
```

按钮规则：

- `ACCEPTING`：禁用并显示加载。
- `ACCEPTED`：不能重复创建任务。
- `DISMISSED`：同页不再出现。
- `ERROR`：显示重试。
- 无 `recommendation:update`：操作按钮禁用或隐藏。
- 无 `recommendation:view`：整栏不渲染且不发请求。

---

## 6. 回答完成后触发

规则：

```text
只监听最后一条 assistant 消息
status = completed
serverId > 0
同一个 localId:serverId 只触发一次
delta 阶段不请求
历史消息加载后不逐条请求
```

现有聊天页已有触发入口，可以直接扩展，不要重写聊天 Store。

请求：

```http
GET /api/v1/recommendations?scene=CHAT&contextType=MESSAGE&contextId={assistantMessageId}&limit=5
```

回答完成后：

1. 立即发起 REST 推荐请求。
2. 同时等待 `recommendation.updated`。
3. REST 和 WebSocket 结果按 `contextId` 合并。
4. 同一个推荐 ID 去重。
5. 上下文不匹配时忽略。

---

## 7. 推荐类型

前端根据 `recommendation.type` 展示：

| type | 标签 | 主操作 |
|---|---|---|
| QUESTION | 巩固练习 | 加入今日计划 |
| KNOWLEDGE_POINT | 知识补充 | 加入计划或查看知识卡 |
| STUDY_TASK | 专项任务 | 加入今日计划 |

题型：

```text
概念判断
条件辨析
基础应用
同类变式
综合练习
```

难度：

```text
基础 / 中等 / 提高
```

不要把后端 `EASY/MEDIUM/HARD` 直接裸露给用户。

---

## 8. 一键加入今日计划

点击：

```text
POST /api/v1/recommendations/{id}/accept
Idempotency-Key: <uuid>

{
  "targetDate": "2026-11-28"
}
```

前端处理：

```text
卡片进入 ACCEPTING
→ 若今日计划未加载，先 loadTodayStudy
→ 调接受接口
→ Insight Store 插入返回的 task
→ 推荐改为 ACCEPTED
→ 显示“已加入今日计划”
→ 提供“查看学习计划”
```

要求：

- 幂等键同一推荐只生成一次。
- 失败重试复用同一幂等键。
- 不能只在前端伪造任务。
- 不能等用户打开学习计划页后才刷新。
- 同一标签页通过共享 Pinia Store 立即出现任务。

Toast：

```text
已加入今日计划
[查看]
```

如果返回目标日期不是今天：

```text
已加入明日学习计划
```

---

## 9. WebSocket

### 推荐生成

监听：

```text
recommendation.updated
```

只接受：

```text
scene = CHAT
contextType = MESSAGE
contextId = 当前助手消息 ID
```

### 计划更新

监听：

```text
study-plan.updated
```

当前在学习计划页时：

- 如果任务 ID 不存在，插入。
- 如果任务已存在，用较新版本覆盖。
- 如果当前不在计划页，更新 Store，不强制跳转。

WebSocket 只负责即时更新，刷新页面仍通过 REST 恢复。

---

## 10. API 与类型

扩展推荐类型：

```ts
export interface Recommendation {
  id: number
  scene: 'CHAT'
  contextType: 'MESSAGE'
  contextId: number
  type: 'QUESTION' | 'KNOWLEDGE_POINT' | 'STUDY_TASK'
  title: string
  reason: string
  reasonTags: string[]
  actionType: 'CREATE_TASK' | 'OPEN_KNOWLEDGE'
  actionLabel: string
  knowledgePoint: {
    id: number
    code: string
    name: string
  }
  question?: {
    id: number
    stemPreview: string
    type: string
    difficulty: 'EASY' | 'MEDIUM' | 'HARD'
    estimatedMinutes: number
  }
  suggestedDueAt: string | null
  status: 'ACTIVE' | 'ACCEPTED' | 'DISMISSED' | 'EXPIRED'
  acceptedTaskId: number | null
  expiresAt: string | null
}
```

所有 API 集中在：

```text
features/insight/api/insight.api.ts
features/chat/recommendation.api.ts
features/question/question.api.ts
```

不让组件直接写 URL。

---

## 11. 题目练习弹窗

点击“开始练习”打开居中 Dialog，不离开答疑会话。

结构：

```text
顶部：知识点 · 难度 · 预计时长
题干
选项
[提交作答]
```

提交后：

```text
回答正确 / 需要复习
正确答案
解析
关联知识点
[完成本次练习]
```

要求：

- 接口不透题。
- 未作答不能提交。
- 提交中防重复点击。
- 已提交 attempt 不能再次提交。
- 点击关闭后保留推荐状态。
- 提交失败允许重试，但 attempt 状态要与后端一致。
- 完成后刷新学习计划任务状态和薄弱标签。

---

## 12. 学习计划即时同步

现有 `todayPlan` 共享 Store。

接受推荐后：

```ts
todayPlan = insertTask(todayPlan, acceptedTask)
```

任务卡在计划页显示：

```text
[AI 推荐] 完备事件组判断
数学 · 8 分钟 · 今天 21:30 截止
```

学习计划必须保留现有任务排序和版本逻辑。

不能直接修改数组却不重算 summary；使用现有 `insertTask`。

---

## 13. 埋点

前端负责 UX 事件：

```text
RECOMMENDATION_IMPRESSION
RECOMMENDATION_CLICKED
RECOMMENDATION_DISMISSED
RECOMMENDATION_ACCEPTED
EXERCISE_STARTED
```

要求：

- 曝光去重。
- 同一推荐一次会话只上报一次曝光。
- 接受由后端业务接口产生事实，前端事件只用于分析。
- 埋点失败不能影响 UI 主流程。
- 不上报完整聊天正文。

---

## 14. 页面状态

必须覆盖：

- 等待回答。
- 推荐骨架。
- 有推荐。
- 已接受。
- 已忽略。
- 推荐过期。
- 无推荐。
- 403。
- 500。
- WebSocket 断开但 REST 可用。
- 移动端抽屉。

空状态：

```text
这次问题暂不需要额外练习
继续提问即可
```

失败：

```text
暂时没能生成建议
[重试]
```

不要因为推荐失败显示“AI 回答失败”。

---

## 15. 响应式

- 1800/1440：三栏。
- 1180：主区保持可读，右栏 280px。
- 1024：收起右栏，顶部按钮打开抽屉。
- 768：会话列表、消息、输入区纵向布局。
- 375：卡片全宽、按钮分行，不能横向滚动。

抽屉宽度：

```text
桌面：400px
手机：92%
```

---

## 16. Mock 先行

在 D 完成前准备：

```text
3 个知识点
5 条推荐：
  - 基础判断题
  - 条件辨析题
  - 变式题
  - 知识点复习
  - 无推荐
状态：
  - ACTIVE
  - ACCEPTING
  - ACCEPTED
  - ERROR
  - EXPIRED
```

Mock 必须与契约字段一致。后端合入后删除生产 Mock 分支，不保留两套字段。

---

## 17. 测试

### 触发

- done 前不请求。
- done 后只请求一次。
- 历史消息不逐条请求。
- 失败不影响 chat。

### 推荐展示

- 三种类型。
- 长理由截断。
- 推荐 ID 去重。
- 上下文隔离。

### 一键采纳

- 加载今日计划。
- 幂等键复用。
- 成功插入任务。
- 重复点击不重复请求。
- `study-plan.updated` 更新其他页面。

### 练习

- 获取题不包含答案。
- 未选择不能提交。
- 重复提交拦截。
- 正误结果展示。
- 完成后任务和薄弱状态更新。

### 响应式

- 1440、1024、768、375。
- 长中文和长标题。
- 无横向滚动。

运行：

```powershell
cd frontend
npm test -- --run
npm run build
```

---

## 18. 与 D 联调

按顺序：

1. D 提供 OpenAPI。
2. E 生成类型。
3. E 用 Mock 验收页面。
4. 切换到真实 GET recommendations。
5. 联调 accept。
6. 验证学习计划即时插入。
7. 联调 WebSocket 推荐。
8. 联调 study-plan.updated。
9. 联调题目练习。
10. 联调薄弱标签。
11. 验证刷新恢复。

任何字段对不上，先改共同契约，不允许前端私自改名。

---

## 19. 页面验收证据

至少提供：

```text
桌面推荐卡
一键采纳成功
学习计划出现任务
移动端抽屉
答题正确
答题错误
无推荐
推荐失败
WebSocket 更新
```

文件名统一：

```text
01-desktop-recommendation.png
02-accepted-task.png
03-study-plan-synced.png
04-mobile-drawer.png
05-exercise-correct.png
06-exercise-wrong.png
07-empty-state.png
08-error-state.png
```

---

## 20. 完成标准

- [ ] 推荐栏在 AI 答疑右侧。
- [ ] 页面视觉完成且适配 1440/1024/768/375。
- [ ] 回答完成前不触发推荐。
- [ ] REST 和 WebSocket 两种更新都处理。
- [ ] 一键采纳自动加入学习计划。
- [ ] 不重复创建任务。
- [ ] 推荐失败不影响答疑。
- [ ] 练习弹窗完整。
- [ ] 正确和错误结果都显示解析。
- [ ] 任务截止提醒链路可演示。
- [ ] 埋点去重且不影响主流程。
- [ ] Mock 已切换真实 API。
- [ ] 前端测试和构建通过。
- [ ] 与 D 完成真实环境全链路验收。
