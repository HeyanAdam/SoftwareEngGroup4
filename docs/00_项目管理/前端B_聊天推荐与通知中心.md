# 前端 B：聊天推荐与通知中心操作指南

> 适用对象：前端 B  
> 建议分支：`feat/frontend-chat-notification`  
> 角色定位：聊天即时推荐 + 全局通知中心 + 前端联调验收负责人  
> 公共契约：[契约_学习计划推荐通知前后端共同契约.md](./契约_学习计划推荐通知前后端共同契约.md)  
> 合作文档：[前端A_学习计划与导学推荐.md](./前端A_学习计划与导学推荐.md)

---

## 1. 你负责什么

你负责 AI 聊天页的即时推荐入口和所有页面的通知入口。

必须完成：

1. 通知中心
   - 顶部铃铛
   - 未读数量角标
   - 通知列表抽屉
   - 单条已读
   - 全部已读
   - 通知空状态、错误、加载状态

2. 聊天页即时推荐
   - 保留现有会话列表和聊天区
   - 新增右侧“接着学什么”
   - 回答完成后加载本次消息推荐
   - 加入任务/忽略推荐
   - 移动端改为抽屉或折叠区

3. 通知实时 Mock
   - 开发阶段定时模拟 `notification.created`
   - 刷新页面后使用 REST 恢复

4. 全局响应式和联调验收
   - 1024px、768px、375px
   - ChatPage + MainLayout + 通知抽屉
   - 与前端 A 的共享推荐组件联调

---

## 2. 你不负责什么

不要做：

- `/study-plans` 页面主体
- 今日任务列表
- 学习计划 Store
- 推荐 API 基础封装
- `RecommendationCard.vue`
- `RecommendationRail.vue`
- 推荐 Mock 基础数据
- 后端代码
- 数据库迁移

不要修改：

```text
frontend/src/features/studyplan/**
frontend/src/features/insight/**
frontend/src/app/stores/insight.ts
frontend/src/shared/constants/permissions.ts
backend/**
```

需要调整共享推荐组件时，联系前端 A 修改。

---

## 3. 文件所有权

### 3.1 你创建或修改

```text
frontend/src/features/notification/**
frontend/src/app/stores/notification.ts
frontend/src/app/layouts/MainLayout.vue
frontend/src/features/chat/ChatPage.vue
frontend/src/features/chat/components/ChatCoachRail.vue
frontend/src/features/notification/realtime/**
frontend/src/features/notification/__tests__/**
```

### 3.2 你依赖但不修改

```text
frontend/src/features/insight/types.ts
frontend/src/features/insight/components/RecommendationRail.vue
frontend/src/app/stores/insight.ts
frontend/src/shared/constants/permissions.ts
```

这些文件属于前端 A。

### 3.3 并行开发顺序

你可以先做不依赖 A 的部分：

```text
1. notification 类型
2. notification API/Mock
3. notification Store
4. NotificationBell
5. NotificationDrawer
6. MainLayout 顶部栏
```

聊天推荐栏依赖 A 的 `RecommendationRail.vue`。

A 推送基础组件后，你执行：

```powershell
git fetch origin
git rebase origin/main
```

前端 A 的基础 PR 必须先合并：

```text
feat/frontend-insight-foundation
```

只有这个基础 PR 合并后，前端 B 才从最新 `main` 创建功能分支。

推荐流程：

1. 前端 A 合并基础 PR。
2. 前端 B 更新 `main`。
3. 创建 `feat/frontend-chat-notification`。
4. 并行完成通知中心和聊天推荐栏。
5. 前端 A 的功能 PR 合并后，再 rebase 一次做最终验收。

---

## 4. 开始前阅读

按顺序阅读：

1. 公共契约。
2. 当前 `ChatPage.vue`。
3. 当前 `MainLayout.vue`。
4. `frontend/src/app/stores/chat.ts`。
5. `frontend/src/shared/api/request.ts`。
6. 前端 A 的 `RecommendationRail.vue`。
7. `frontend/src/shared/constants/permissions.ts`。

重点理解：

- 聊天 Store 已经有发送、重试、停止、断线恢复逻辑。
- 不要重写 Chat Store。
- 推荐是聊天区旁的独立栏，不是消息气泡。
- 通知是全局功能，不只在聊天页存在。
- 前端不能自己计算“正式任务是否到期”。

---

## 5. GitHub 操作

### 5.1 开始条件

先确认前端 A 的基础 PR 已合并：

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git ls-files frontend/src/features/insight/components/RecommendationRail.vue
git ls-files frontend/src/shared/constants/permissions.ts
```

第一条 `git ls-files` 必须能找到 `RecommendationRail.vue`。找不到说明基础 PR 还没合并，不要继续创建依赖它的功能分支。

### 5.2 创建分支

```powershell
git fetch origin
git switch main
git pull --ff-only origin main
git switch -c feat/frontend-chat-notification
git push -u origin feat/frontend-chat-notification
```

### 5.3 第一次提交：通知中心

完成通知 API、Store、铃铛和抽屉后：

```powershell
git add frontend/src/features/notification
git add frontend/src/app/stores/notification.ts
git add frontend/src/app/layouts/MainLayout.vue
git commit -m "feat(frontend): 增加学生端通知中心"
git push
```

### 5.4 前端 A 功能 PR 合并后同步

```powershell
git fetch origin
git switch feat/frontend-chat-notification
git rebase origin/main
```

然后完成最终聊天推荐联调。

### 5.5 发生冲突

1. `git status` 查看冲突文件。
2. 只处理自己负责文件。
3. 如果冲突发生在 A 的推荐组件、权限常量或 Store：
   - 不要自行选择一边。
   - 联系 A。
4. 运行 `npm run build`。
5. `git add <文件>`。
6. `git rebase --continue`。

无法继续：

```powershell
git rebase --abort
```

### 5.6 创建 PR

```powershell
gh pr create --base main --head feat/frontend-chat-notification --title "feat(frontend): 聊天推荐与通知中心"
```

建议在前端 A 的功能 PR 合并后完成最终 PR Review。

---

## 6. 本地开发

```powershell
cd frontend
npm install
npm run dev
```

主要页面：

```text
http://localhost:5173/chat
```

如果 A 的页面还没合并，也可以先通过独立通知组件预览，不要复制到临时生产文件。

---

## 7. 第一步：通知类型

创建：

```text
frontend/src/features/notification/types.ts
```

### 7.1 通知

```ts
export type NotificationType =
  | 'TASK_DUE'
  | 'TASK_OVERDUE'
  | 'DAILY_PLAN'
  | 'WEEKLY_REPORT'
  | 'EXAM_MILESTONE'

export type NotificationSeverity = 'INFO' | 'WARNING' | 'URGENT'

export interface UserNotification {
  id: number
  type: NotificationType
  severity: NotificationSeverity
  title: string
  content: string
  actionPath: string | null
  read: boolean
  createdAt: string
  readAt: string | null
}
```

### 7.2 分页

后端沿用项目现有 `R.PageData`：

```ts
export interface NotificationPage {
  list: UserNotification[]
  total: number
  page_num: number
  page_size: number
}
```

不要写 `items/pageNum/pageSize`。

### 7.3 实时事件

```ts
export interface NotificationCreatedEvent {
  version: 1
  type: 'notification.created'
  requestId: string
  serverTime: string
  data: {
    eventId: string
    notification: UserNotification
    unreadCount: number
  }
}
```

---

## 8. 第二步：通知 API

创建：

```text
frontend/src/features/notification/notification.api.ts
frontend/src/features/notification/notification.mock.ts
```

路径：

```ts
export const NOTIFICATION_PATHS = {
  unreadCount: '/notifications/unread-count',
  list: '/notifications',
  read: (id: number) => `/notifications/${id}/read`,
  readAll: '/notifications/read-all',
} as const
```

函数：

```ts
fetchUnreadCount(): Promise<{ unreadCount: number }>
fetchNotifications(params): Promise<NotificationPage>
markNotificationRead(id): Promise<{
  id: number
  read: boolean
  unreadCount: number
}>
markAllNotificationsRead(): Promise<{
  updated: number
  unreadCount: number
}>
```

查询参数：

```text
status=UNREAD|ALL
page_num=1
page_size=20
```

Mock 开关：

```js
localStorage.setItem('kaoyan.notification.mock', 'on')
location.reload()
```

关闭：

```js
localStorage.removeItem('kaoyan.notification.mock')
location.reload()
```

Mock 只在 API 层生效。

---

## 9. 第三步：通知 Store

创建：

```text
frontend/src/app/stores/notification.ts
```

状态：

```ts
interface NotificationState {
  list: UserNotification[]
  unreadCount: number
  total: number
  pageNum: number
  pageSize: number
  loadingCount: boolean
  loadingList: boolean
  markingIds: number[]
  errorMessage: string
  dataMode: 'mock' | 'api'
  seenEventIds: string[]
}
```

Action：

```text
loadUnreadCount()
loadNotifications(reset)
markRead(id)
markAllRead()
pushNotification(event)
reset()
```

### 9.1 pushNotification

必须：

1. 检查 `event.data.eventId` 是否已经处理。
2. 按 `notification.id` 判断是否已存在。
3. 已存在就更新，不重复插入。
4. `unreadCount` 以事件中的值为准。
5. 显示轻量 Toast。

不要在 Store 中操作 DOM。

### 9.2 已读

以接口返回的最新 `unreadCount` 为准，不要只做本地减 1。

---

## 10. 第四步：通知铃铛

创建：

```text
frontend/src/features/notification/components/NotificationBell.vue
```

显示：

- 铃铛按钮
- `unreadCount > 0` 时显示角标
- `unreadCount > 99` 显示 `99+`
- loading 时禁用或显示淡状态

权限：

```ts
import { PERMISSIONS } from '../../../shared/constants/permissions'
```

没有 `notification:view` 时不渲染铃铛。

注意：

前端显隐不替代后端 403。

---

## 11. 第五步：通知抽屉

创建：

```text
frontend/src/features/notification/components/NotificationDrawer.vue
```

建议使用 `el-drawer`：

- 桌面宽约 380px
- 手机宽接近 100%
- 标题“通知中心”
- 右上角“全部已读”
- 时间倒序
- 未读点/背景区分
- 支持加载更多
- 空状态
- 错误重试

单条点击流程：

```text
点击通知
  → 未读则调 markRead
  → 更新未读数
  → actionPath 合法时跳转
```

`actionPath` 安全规则：

```ts
if (path && path.startsWith('/') && !path.startsWith('//')) {
  router.push(path)
}
```

禁止 `javascript:`、外站 URL 和 `//host`。

移动端：

- drawer 可关闭
- 通知正文自动换行
- 操作按钮不被底部遮挡

---

## 12. 第六步：接入 MainLayout

修改：

```text
frontend/src/app/layouts/MainLayout.vue
```

顶部栏增加：

```vue
<NotificationBell
  :unread-count="notification.unreadCount"
  @open="drawerVisible = true"
/>

<NotificationDrawer
  v-model="drawerVisible"
/>
```

页面挂载：

```text
loadUnreadCount()
```

不要在主布局内写正式定时轮询替代 WebSocket。

---

## 13. 第七步：聊天推荐栏

修改：

```text
frontend/src/features/chat/ChatPage.vue
```

可选择创建：

```text
frontend/src/features/chat/components/ChatCoachRail.vue
```

建议布局：

```text
会话列表 | 聊天主区 | 推荐栏
```

推荐栏宽约 280px。

### 13.1 首次进入

进入聊天页或切换会话：

```text
loadRecommendations('CHAT', {
  contextType: 'CONVERSATION',
  contextId: conversationId,
})
```

### 13.2 回答完成

监听现有 Chat Store 的消息状态。

当助手消息：

```text
status === 'completed'
serverId 存在
```

调用：

```text
loadRecommendations('CHAT', {
  contextType: 'MESSAGE',
  contextId: assistantMessage.serverId,
})
```

推荐失败：

- 不把聊天消息标记为失败
- 推荐栏显示“暂时无法生成建议”
- 提供重试

不要在每次 delta 到达时请求推荐。

### 13.3 只有当前消息触发

避免历史消息加载后逐条请求推荐。

建议：

- 页面加载历史时用 `CONVERSATION`
- 新生成完成时用具体 `MESSAGE`

### 13.4 推荐栏

使用 A 的：

```vue
<RecommendationRail
  :items="insight.recommendations"
  :loading="insight.loadingRecommendations"
  :accepting-ids="insight.acceptingRecommendationIds"
  context-label="根据本次答疑实时生成"
  @accept="handleAccept"
  @dismiss="handleDismiss"
  @retry="reloadRecommendations"
/>
```

不复制推荐卡片。

### 13.5 接受与忽略

直接调用 A 的 Insight Store：

```text
acceptRecommendation
dismissRecommendation
```

不要另建第二份推荐 Store。

---

## 14. 第八步：聊天页响应式

### 桌面

```text
> 1200px：会话列表 + 聊天区 + 推荐栏
```

### 中等宽度

```text
900～1200px：
- 推荐栏缩到 240px
- 推荐理由限制 2～3 行
- 会话列表可缩窄
```

### 窄屏

```text
< 900px：
- 会话列表移到上方
- 推荐栏改为“导学建议”按钮 + 抽屉
- 推荐栏不挤压输入框
```

### 手机

```text
< 600px：
- 输入框和发送按钮可见
- 抽屉可滚动
- 通知和推荐按钮不重叠
```

检查：

```text
1440px
1024px
768px
375px
```

---

## 15. 第九步：通知实时 Mock

创建：

```text
frontend/src/features/notification/realtime/notificationRealtime.mock.ts
```

Mock 行为：

- 每 15～30 秒发送一条通知
- 页面卸载时停止 timer
- 只生成一次
- 刷新后可重新触发

示例事件：

```json
{
  "version": 1,
  "type": "notification.created",
  "requestId": "mock-notice-1",
  "serverTime": "2026-11-26T21:00:00+08:00",
  "data": {
    "eventId": "mock-event-1",
    "notification": {
      "id": 8001,
      "type": "TASK_DUE",
      "severity": "WARNING",
      "title": "任务即将截止",
      "content": "“矩阵相似对角化”将在 30 分钟后截止。",
      "actionPath": "/study-plans",
      "read": false,
      "createdAt": "2026-11-26T21:00:00+08:00",
      "readAt": null
    },
    "unreadCount": 3
  }
}
```

正式接入时必须使用后端真实事件，前端 Mock 不得在生产环境自动运行。

---

## 16. 第十步：正式 WebSocket 接入

后端完成后：

1. 不新建第二套业务 Store。
2. 复用登录态和现有实时票据。
3. 在通知适配层解析：
   - `notification.created`
   - `recommendation.updated`
4. 未知消息忽略并记录开发日志。
5. 重连后重新拉取未读数和当前推荐。

如果现有 Chat 连接只能在聊天页建立：

- 先与组长和后端确认是否提升为学生端全局连接。
- 不要在 `MainLayout` 和 `ChatPage` 各开一个 WebSocket 后长期保留。
- 短期演示可以用 Mock，但不能把双连接方案写进最终架构。

---

## 17. 测试

创建：

```text
frontend/src/features/notification/__tests__/notification.spec.ts
```

至少测试：

- 未读数角标
- 0 条未读不显示角标
- 相同 eventId 去重
- 相同 notificationId 不重复插入
- 单条已读使用接口返回值
- 全部已读后为 0
- 非法 actionPath 不跳转
- Mock timer 在卸载时清理

聊天集成检查：

- 回答完成后只触发一次推荐请求
- delta 过程中不触发
- 推荐失败不影响聊天完成态
- 移动端推荐 drawer 可关闭

运行：

```powershell
npm run test
npm run build
```

---

## 18. 提交建议

```text
feat(frontend): 增加通知类型与接口适配
feat(frontend): 增加学生端通知铃铛和抽屉
feat(frontend): 接入聊天即时导学推荐
test(frontend): 补充通知去重与聊天推荐测试
```

检查：

```powershell
git status
git diff --stat
git diff -- frontend/src/features/notification frontend/src/app/layouts/MainLayout.vue frontend/src/features/chat/ChatPage.vue
```

不要 `git add .`。

---

## 19. PR 模板

```markdown
## 本次修改

- 学生端通知铃铛与通知抽屉
- 通知 API、Mock、Store
- 聊天页右侧导学推荐
- 聊天回答完成后的推荐加载
- 移动端推荐抽屉

## 依赖

- 依赖前端 A 的 RecommendationRail
- 依赖公共契约 v1.0

## 范围

- [x] 只修改前端 B 所属文件
- [ ] 未修改 studyplan/insight/store 基础文件
- [ ] 未修改 backend

## 验证

- [ ] npm run test
- [ ] npm run build
- [ ] 1440/1024/768/375 截图
- [ ] 通知 Mock 实时事件
- [ ] 推荐接受与忽略
- [ ] 无重复通知

## 截图

在这里上传聊天推荐和通知中心截图。
```

---

## 20. 完成标准

- [ ] 通知类型与契约一致
- [ ] 通知分页使用 `list/page_num/page_size`
- [ ] 铃铛未读数正确
- [ ] 通知抽屉可用
- [ ] 单条已读/全部已读正确
- [ ] 通知按 id 和 eventId 去重
- [ ] actionPath 安全校验
- [ ] 聊天页右侧推荐栏可用
- [ ] 只有回答完成后触发推荐
- [ ] 推荐失败不影响聊天
- [ ] 使用 A 的共享推荐组件
- [ ] 移动端推荐抽屉正常
- [ ] `npm run test` 通过
- [ ] `npm run build` 通过
- [ ] 三种以上宽度截图
- [ ] PR 已邀请前端 A 和组长 Review

---

## 21. 第一条执行消息

> 你负责前端 B。先等前端 A 的 `feat/frontend-insight-foundation` 合并到最新 `main`，再从 `main` 创建 `feat/frontend-chat-notification`。完成通知类型、API、Mock、Store、铃铛、抽屉、MainLayout 和 ChatPage 推荐栏。不要修改学习计划、推荐基础组件、共享权限常量或后端。前端 A 的功能 PR 合并后再 rebase 做最终联调。回答 `done` 后才请求推荐。两个测试命令必须通过后再提 PR。
