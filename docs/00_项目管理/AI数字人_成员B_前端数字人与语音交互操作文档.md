# AI 数字人模块：成员 B 操作文档

> **历史记录（2026-12-19）**：本文是 AI 数字人阶段的设计/操作文档，正文保留历史设计；**当前实现以代码与 [`三任务当前实现索引`](./三任务当前实现索引.md) 为准**。当前差异：  
> - **形象**：纯内联 SVG + CSS 状态动画（`DigitalAvatar.vue`），**不引入 Live2D / pixi.js / 模型资源 / 逐字口型同步**；  
> - **语音**：浏览器 `speechSynthesis` TTS 朗读，唯一入口 `lib/speech.ts` 的 `startSpeech(token, text)`（聊天自动/手动朗读、桌宠提醒、问候朗读、复试念题共用，token 守卫状态）；**语音识别输入（SpeechRecognition、麦克风按钮）已移除**；  
> - **桌宠**：固定角落 + 手动拖拽 + 位置记忆（localStorage）+ 暂时隐藏 + 快捷面板 + 提醒气泡；**自动巡游与边界避让已移除**；  
> - **打卡**：打卡卡片 + 打卡弹窗；**近七天打卡日历条（CheckinCalendarStrip）已移除**（后端 `GET /persona/checkins` 保留但前端不调用）；  
> - **数据**：无前端 mock（`persona.mock.ts`、`isPersonaMockEnabled` 已删除），始终调用真实接口；后端已删除 `autoMoveEnabled`、`avatarStyle`（迁移 V57），前端类型与适配层同步删除，`autoRead` 缺省兜底与服务端一致为 `true`；  
> - **状态**：仅 `idle` / `thinking` / `speaking`（无 `listening`）。  
> 已移除项所在章节标题或开头均标注“已移除（2026-12-19）”。

> 文档版本：2026-12-08  
> 负责人：成员 B（前端数字人与交互）  
> 建议分支：`feature/persona-frontend`  
> 建议工作量：5 个有效开发日  
> 最终集成分支：`feature/persona-integration`

## 1. 模块目标

成员 B 负责把后端数字人能力呈现在学生端，完成：

1. 可见的 2D 数字人形象和状态动画。
2. 学霸、温柔、严管三种模式的切换和视觉反馈。
3. 浏览器文字转语音朗读。
4. ~~浏览器语音识别输入~~（2026-12-19 简化已移除，保留文字输入 + TTS 朗读）。
5. 每日打卡和连续打卡展示。
6. 今日任务、逾期任务和数字人问候。
7. 在学生端所有主要页面显示一个全局悬浮数字人，类似桌宠。
8. ~~桌宠支持有边界的自动巡游~~（2026-12-19 简化已移除）；桌宠保留固定角落、手动自由拖动与位置记忆。
9. 聊天页中的数字人朗读、思考和说话状态联动。
10. 无语音能力、接口失败、无权限等降级状态。

成员 B 不写数据库、不写后端 Controller，也不修改 AI Prompt。后端契约以成员 A 的接口为准。

## 2. 开始前必须完成

### 2.1 确认项目基线

1. 前端可以执行 `npm run dev`。
2. 学生账号可以登录。
3. `/chat` 页面可以正常显示会话和发送消息。
4. 现有聊天、通知、学习计划页面没有未处理的主流程错误。
5. 与成员 A 确认本文第 4 节的接口契约。

建议执行：

```powershell
cd frontend
npm test
npm run build
```

### 2.2 阅读现有代码

成员 B 至少阅读：

- `frontend/src/app/router/index.ts`
- `frontend/src/app/layouts/MainLayout.vue`
- `frontend/src/app/stores/chat.ts`
- `frontend/src/app/stores/notification.ts`
- `frontend/src/features/chat/ChatPage.vue`
- `frontend/src/features/chat/components/ChatComposer.vue`
- `frontend/src/features/chat/components/ChatMessageItem.vue`
- `frontend/src/shared/api/request.ts`
- `frontend/src/shared/constants/permissions.ts`

### 2.3 浏览器能力边界

- 文字转语音使用 `window.speechSynthesis`，现代桌面浏览器普遍支持。
- 桌面端常见浏览器均可使用；不支持语音合成时隐藏朗读按钮，但仍保留全部文字功能和数字人动画。
- ~~语音识别（`SpeechRecognition` / `webkitSpeechRecognition`）与麦克风权限处理~~：2026-12-19 简化已移除，交互改为文字输入 + TTS 朗读。

## 3. 五天开发顺序

| 日期 | 成员 B 工作 | 当天验收 |
| --- | --- | --- |
| 第 1 天 | 建立 `features/persona`、类型、API、Pinia Store；添加路由和菜单 | 页面可打开 `/persona`，接口字段与后端对齐（原 Mock 已移除） |
| 第 2 天 | 完成 `DigitalAvatar`、模式选择器、页面骨架、全局挂载、手动拖动 | 三种模式视觉明显不同；切换页面时桌宠不重建；拖动不越界 |
| 第 3 天 | 完成打卡卡、今日概览、连续天数和接口接入 | 打卡成功后刷新仍然生效 |
| 第 4 天 | 完成 TTS 朗读（`lib/speech.ts`）、聊天页数字人联动 | 能朗读 AI 回答，数字人进入 speaking 状态 |
| 第 5 天 | 完成提醒气泡、错误态、单测和联调（自动巡游、语音输入、Mock 已取消） | 桌宠不遮挡输入和弹窗，前后端测试通过 |

## 4. 冻结的接口和类型

统一由 `shared/api/request.ts` 携带 `/api/v1` 前缀和 Token，不要另建 Axios 实例。

### 4.1 接口路径

```ts
export const PERSONA_PATHS = {
  settings: '/persona/settings',
  overview: '/persona/overview',
  checkinToday: '/persona/checkins/today',
  checkins: '/persona/checkins',
} as const
```

### 4.2 前端类型

```ts
export type PersonaMode = 'scholar' | 'gentle' | 'strict'
export type CheckinMood = 'great' | 'good' | 'normal' | 'low'
export type PersonaSpeechState = 'idle' | 'thinking' | 'speaking'

export interface PersonaSettings {
  mode: PersonaMode
  voiceEnabled: boolean
  autoRead: boolean
  speechRate: number // 0.70 ~ 1.30
}

export interface PersonaOverview {
  settings: PersonaSettings
  greeting: string
  todayCheckedIn: boolean
  currentStreakDays: number
  weekCheckinCount: number
  todayTaskCount: number
  completedTaskCount: number
  overdueTaskCount: number
  estimatedStudyMinutes: number
}

export interface CheckinPayload {
  studyMinutes?: number
  mood: CheckinMood
  note?: string
}

export interface CheckinResult {
  checkinDate: string
  checkedIn: boolean
  studyMinutes: number
  mood: CheckinMood
  currentStreakDays: number
  encouragement: string
}

export const PERSONA_PET_POSITION_KEY = 'kaoyan.persona.pet.position.v1'
export const PERSONA_PET_HIDDEN_KEY = 'kaoyan.persona.pet.hidden.v1'
```

说明（2026-12-19 与 `types.ts` 对齐）：

- 前端内部枚举统一小写，`persona.api.ts` 的 `normalizePersonaMode` / `normalizeCheckinMood` 兼容后端大写，提交/保存时再转大写。
- 后端 `PersonaSettingsVO` 仍返回 `autoMoveEnabled`、`avatarStyle`，简化后的前端**忽略这两个字段**，不再提交。
- 其余字段名与后端 camelCase 完全一致，不要把 `voice_enabled`、`voiceEnabled` 混用。

## 5. 前端目录结构

新增：

```text
frontend/src/features/persona/
├── PersonaPage.vue
├── api/
│   └── persona.api.ts
├── components/
│   ├── DigitalAvatar.vue
│   ├── PersonaBubble.vue
│   ├── PersonaModeSelector.vue
│   ├── PersonaOverviewCards.vue
│   ├── CheckinCard.vue
│   ├── CheckinDialog.vue
│   └── PersonaPet.vue
├── lib/
│   ├── speech.ts
│   └── persona.copy.ts
├── types.ts
└── __tests__/
    ├── persona.api.spec.ts
    └── speech.spec.ts
```

新增 Store：

```text
frontend/src/app/stores/persona.ts
```

## 6. 路由和菜单

在 `frontend/src/app/router/index.ts` 的学生端路由增加：

```ts
{
  path: 'persona',
  name: 'Persona',
  component: () => import('../../features/persona/PersonaPage.vue'),
  meta: { permission: 'persona:view' },
}
```

在 `shared/constants/permissions.ts` 增加：

```ts
PERSONA_VIEW: 'persona:view',
PERSONA_UPDATE: 'persona:update',
```

在 `MainLayout.vue` 的侧栏中，把“AI 伴学”放在“学习计划”之前或之后，并使用：

```ts
v-if="hasPermission(PERMISSIONS.PERSONA_VIEW)"
```

菜单顺序建议：

```text
AI 伴学 → 学习计划 → 学习设置 → 文件 → 资料搜索 → AI 答疑
```

AI 伴学是入口页，AI 答疑是具体学习动作，两者不要合并成一个菜单。

### 6.1 全局悬浮数字人如何挂载

全局数字人必须只挂载一次，建议放在：

```text
frontend/src/app/layouts/MainLayout.vue
```

位置示意：

```vue
<el-container class="layout">
  ...
  <el-main class="layout__main">
    <router-view />
  </el-main>

  <PersonaPet
    v-if="showPersonaPet"
    :mode="personaStore.overview?.settings.mode ?? 'GENTLE'"
    :state="personaStore.speechState"
    @open-panel="petPanelVisible = true"
  />
</el-container>
```

硬性规则：

1. `PersonaPet` 放在 `router-view` 外，不能在每个页面重复引入。
2. 路由切换时组件不销毁，待机状态和展开状态保持连续。
3. 登录页和后台管理页不显示桌宠。
4. 完整 `/persona` 页面隐藏桌宠，避免两个数字人同时出现。
5. 学生没有 `persona:view` 权限时不显示。
6. 用户选择“隐藏桌宠”后只隐藏悬浮版本，仍可从“AI 伴学”菜单进入完整页面。
7. 桌宠可见性保存在 `localStorage`，但不保存录音、聊天内容等敏感数据。

默认位置：

```text
桌面端：右下角，距右边和下边 20～24px
平板端：右下角，尺寸缩小
手机端：右下角，只显示 52～60px 的圆形头像
```

桌宠默认出现在右下角，但允许用户手动拖动。自动巡游时必须始终留在安全区域内，不能离开浏览器可视区域。桌宠位置保存到 `localStorage`，不使用后端坐标接口。

## 7. Pinia Store 实现

创建 `usePersonaStore`。

需要维护：

```ts
overview: PersonaOverview | null
loading: boolean
savingSettings: boolean
checkingIn: boolean
errorMessage: string
speechState: 'idle' | 'thinking' | 'speaking'
pendingChatPrompt: string
```

主要 action：

```ts
loadOverview()
saveSettings(partialSettings)
setMode(mode)
checkin(payload)
reset()
openChatWithPrompt(prompt)
```

规则：

1. `loadOverview` 是页面进入时的唯一总数据请求。
2. 设置成功后先用接口返回值覆盖 Store，不要只做本地修改。
3. 打卡成功后重新加载 overview 或使用服务端返回值更新连续天数。
4. 退出登录时清空 `overview` 和 `pendingChatPrompt`。
5. Store 不直接调用 `speechSynthesis`，语音由组件或 `speech.ts` 管理。
6. Store 不保存 `autoMoveEnabled`（前端已忽略该字段），也不保存每一帧坐标。
7. 桌宠坐标与隐藏状态由 `PersonaPet.vue` 管理，分别写入 `localStorage` 的 `kaoyan.persona.pet.position.v1`、`kaoyan.persona.pet.hidden.v1`（原 `petMotion.ts` 已移除）。

## 8. API 层

创建 `persona.api.ts`：

```ts
import { get, put } from '../../../shared/api/request'
import type {
  CheckinPayload,
  CheckinResult,
  PersonaOverview,
  PersonaSettings,
} from '../types'
```

函数建议：

```ts
fetchPersonaOverview(): Promise<PersonaOverview>
fetchPersonaSettings(): Promise<PersonaSettings>
savePersonaSettings(payload: Partial<PersonaSettings>): Promise<PersonaSettings>
checkinToday(payload: CheckinPayload): Promise<CheckinResult>
```

2026-12-19 更新：前端 mock 层已删除（`isPersonaMockEnabled`、`localStorage['kaoyan.persona.mock']` 与 `mock/persona.mock.ts` 均不存在），`persona.api.ts` 只保留上述四个真实接口函数，并附带 `normalizePersonaMode`、`normalizeCheckinMood`、`clampSpeechRate` 与 `adaptSettings` / `adaptOverview` / `adaptCheckinResult` 等归一化函数；页面始终调用真实后端，无 Mock 开关。

## 9. DigitalAvatar 组件

### 9.1 技术选择

使用内联 SVG 加 CSS 动画，不引入 3D 或人物模型依赖。

> 2026-12-19 简化后确认：`DigitalAvatar.vue` 是唯一形象实现；原 Live2D / pixi.js 依赖、`public/live2d` 模型资源、逐字口型同步（`mouthBus` / `onboundary`）均已移除，状态动画仅由 CSS class 驱动（`idle` 眨眼、`thinking` 光环旋转、`speaking` 嘴型开合）。

理由：

- 两周内可完成。
- 不依赖外部资源加载。
- 可控的不同状态。
- 桌面和移动端都清晰。

### 9.2 Props

```ts
interface Props {
  mode: PersonaMode
  state: 'idle' | 'listening' | 'thinking' | 'speaking'
  size?: 'sm' | 'md' | 'lg'
}
```

### 9.3 状态

| 状态 | 动画 |
| --- | --- |
| `idle` | 轻微呼吸、眨眼 |
| `listening` | 头像周围波纹、麦克风图标 |
| `thinking` | 三个加载点、目光上移 |
| `speaking` | 嘴部开合、轻微点头 |

### 9.4 三种模式视觉

| 模式 | 主色 | 标记 | 动效 |
| --- | --- | --- | --- |
| 学霸 | 绿色 | 书和星标 | 节奏较快，显示专注状态 |
| 温柔 | 暖橙或浅绿 | 心形或小灯 | 呼吸动画舒缓 |
| 严管 | 橙红 | 时钟 | 视线直接，提醒更强 |

### 9.5 可访问性

- 容器提供 `role="img"`。
- `aria-label` 根据模式和状态变化。
- 用户开启“减少动态效果”时关闭或降低动画。
- 动画不能成为唯一状态表达，旁边要有文字标签。

## 10. 模式选择器

三种模式使用三张按钮卡或分段控件，不使用普通下拉框，保证用户能理解差异。

每项显示：

```text
学霸模式
高密度任务 / 强化练习 / 原理追问

温柔模式
情绪安抚 / 小步推进 / 鼓励式反馈

严管模式
明确截止 / 逾期优先 / 执行复盘
```

交互规则：

1. 点击后按钮先显示 loading。
2. 调用 `setMode`。
3. 成功后数字人换了主题和问候语。
4. 失败时恢复原模式并提示，不允许 UI 假装成功。
5. 切换模式后，下一次 AI 答疑自动使用新风格，无需重新登录。

### 10.1 自动巡游开关（已移除，2026-12-19）

> 简化后模式选择器下方不再提供“自动巡游”开关，`PersonaModeSelector.vue` 只保留三模式卡片；本节以下为历史设计记录。

在模式选择器下方增加一个独立开关：

```text
自动巡游
空闲时让桌宠在页面安全区域间缓慢移动
[开/关]
```

开关规则：

1. 开关值来自 `settings.autoMoveEnabled`。
2. 切换时立即调用 `saveSettings({ autoMoveEnabled })`。
3. 保存中禁用重复点击。
4. 保存成功以服务端返回值为准。
5. 保存失败恢复旧值，并停止本次已启动的运动。
6. 开关只影响自动巡游，不影响手动拖动。
7. 桌宠展开面板提供同一个开关，两处状态必须同步。
8. 开启后至少等待 8 秒，不能立即移动。
9. 关闭后立刻取消定时器和当前自动移动。

## 11. AI 伴学主页

`PersonaPage.vue` 建议布局：

```text
顶部：AI 伴学标题 + 语音开关

左栏：大号 DigitalAvatar
      PersonaBubble 显示 greeting
      三个快捷提问按钮

右栏：
      模式选择器
      自动巡游开关
      今日学习概览
      打卡卡片
      最近七天打卡
```

快捷提问建议：

- “今天应该先学什么？”
- “我有点焦虑，陪我梳理一下”
- “检查我的任务进度”
- “帮我制定今晚的最小目标”

点击快捷提问：

1. 写入 `personaStore.pendingChatPrompt`。
2. 路由跳到 `/chat`。
3. `ChatPage` 挂载后读取该值，填入输入框并清空 Store。
4. 不自动发送，让用户确认。

## 12. 今日概览卡

显示四项，不要堆太多指标：

- 今日任务：已完成 / 总数。
- 逾期任务。
- 今日预计学习分钟。
- 当前连续打卡。

没有任务时显示“先去学习计划添加任务”，并给 `/study-plans` 链接。

接口失败时：

- 页面保留数字人和模式设置。
- 概览区域显示错误和重试。
- 不把整个页面变成白屏。

## 13. 打卡功能

### 13.1 打卡入口

未打卡：

```text
今日还未打卡
记录今天的学习状态
[完成打卡]
```

已打卡：

```text
今日已打卡
学习 75 分钟 · 状态不错
[更新记录]
```

### 13.2 打卡弹窗

字段：

- 今日状态：很好 / 不错 / 一般 / 低落。
- 学习分钟：可空，默认填入今日已完成任务预计分钟。
- 备注：最多 200 字。

不允许必填大量字段。MVP 的目标是让用户愿意每天打卡。

### 13.3 情绪反馈

当用户选择“低落”：

- 不用红色警告。
- 显示“今天先完成最小任务也算进步”。
- 提供“我想和 AI 聊聊”按钮，跳转聊天并带入安抚提示。

遇到严重心理危机词汇时，前端不能自行诊断。AI 后端 Prompt 负责引导求助，页面可以提供“联系信任的人或学校心理中心”的固定提示。

## 14. 文字转语音

### 14.1 speech.ts 封装

不要在每个组件里直接调用浏览器 API。创建纯函数和控制器：

```ts
export function isSpeechSynthesisSupported(): boolean
export function speakText(text: string, options: {
  rate: number
  lang?: string
  onStart?: () => void
  onEnd?: () => void
  onError?: (message: string) => void
}): void
export function stopSpeaking(): void
```

实现要求：

1. 优先选择 `zh-CN` 声音。
2. 去除 Markdown 标记、代码块、公式分隔符后再朗读。
3. 单次朗读文本建议截断到 1200 字，超出部分提示“内容较长，可继续阅读文字”。
4. 开始朗读前调用 `speechSynthesis.cancel()`，避免两段声音重叠。
5. 页面卸载、停止生成、切换会话时调用 `cancel()`。
6. `onerror` 不弹浏览器原始错误码，统一转为中文提示。
7. 不支持时返回 false，让 UI 隐藏或禁用朗读。

### 14.2 自动朗读

只有同时满足以下条件才自动朗读：

- `voiceEnabled === true`
- `autoRead === true`
- 助手消息状态从 `streaming` 变成 `completed`
- 消息属于当前会话
- 用户当前页面可见

禁止：

- 页面刚打开时把历史消息全部读一遍。
- 流式过程中每个 delta 都朗读一次。
- 用户已停止生成后继续朗读。

建议记录最后已朗读的 `serverId` 或 `localId`，防重复。

## 15. 语音输入（已移除，2026-12-19）

> 简化后已删除 `SpeechRecognition` 输入与 `ChatComposer.vue` 的麦克风按钮，`PersonaSpeechState` 不再包含 `listening`；用户统一通过文字输入提问，AI 回答由 TTS 朗读。本节以下为历史设计记录。

### 15.1 兼容类型

浏览器 `SpeechRecognition` 类型不一定在当前 TypeScript 标准库中，可在 `speech.ts` 附近增加最小类型声明，不引入大型语音库。

### 15.2 ChatComposer 修改

增加：

- 麦克风按钮。
- `recognizing` 状态。
- 识别中的红色脉冲和“正在听…”。
- 点击停止录音。

识别结果：

- 中间结果实时填入输入框。
- 最终结果保留在输入框。
- 默认不自动发送，用户确认后发送。
- 用户取消或拒绝权限时恢复原输入内容。

### 15.3 与数字人状态联动

开始识别时：

```ts
personaStore.speechState = 'listening'
```

识别结束、失败或取消时恢复：

```ts
personaStore.speechState = 'idle'
```

播放回答时：

```ts
personaStore.speechState = 'speaking'
```

结束后恢复 `idle`。

## 16. 全局悬浮桌宠与聊天联动

### 16.1 桌宠的两级形态

收起态：

- 52～88px 的数字人头像。
- 轻微呼吸和眨眼。
- 右上角可显示任务提醒红点。
- 不显示大段文字。

展开态：

- 数字人头像。
- 当前模式标签。
- 一句问候或任务提醒。
- 今日任务完成数和逾期数。
- “去打卡”按钮。
- 三个快捷问题。
- “进入 AI 伴学”和“暂时隐藏”按钮。
- 自动巡游开关。

展开面板最大宽度约 320px。点击页面空白处、再次点击桌宠或按 `Esc` 应收起。

### 16.2 手动拖动

手动拖动是自动巡游的基础能力，必须先完成。

#### 事件实现

1. 在桌宠头像上监听 `pointerdown`。
2. 调用 `setPointerCapture(pointerId)`，保证指针移出桌宠后仍能继续拖动。
3. 记录起始指针位置和桌宠起始坐标。
4. `pointermove` 时计算位移。
5. 位移超过 `5px` 后进入 `dragging`，否则仍视为点击。
6. `pointerup` 和 `pointercancel` 必须结束拖动并释放 pointer capture。
7. 拖动时关闭 CSS 位移动画，避免出现拖影。
8. 拖动期间给页面临时加 `user-select: none`，结束后恢复。

#### 坐标模型

使用固定定位和 `transform`：

```css
.persona-pet {
  position: fixed;
  left: 0;
  top: 0;
  z-index: 1800;
  transform: translate3d(var(--pet-x), var(--pet-y), 0);
  will-change: transform;
}
```

不要每帧修改 `left/top`，统一修改 `transform`，减少布局重排。

#### 边界约束

桌宠左上角坐标必须满足：

```text
minX = sidebarWidth + pageMargin
minY = headerHeight + pageMargin
maxX = viewportWidth - petWidth - pageMargin
maxY = viewportHeight - petHeight - pageMargin
```

建议值：

- `pageMargin = 20`
- `headerHeight = 64`
- 桌面端 `sidebarWidth = 232`
- 桌面端桌宠宽度和高度为 84px
- 手机端桌宠宽度和高度为 56px

如果 `maxX < minX` 或 `maxY < minY`，桌宠固定在可显示角落，不允许继续移动。

#### 点击和拖动区分

- 指针总位移小于 `5px` 且持续时间小于 `500ms`，判定为点击，展开或收起面板。
- 指针总位移达到 `5px`，判定为拖动。
- 拖动结束后 300ms 内忽略点击事件，防止松手时误展开。

#### 位置恢复

`localStorage` key 建议：

```text
kaoyan.persona.pet.position.v1
```

保存内容：

```json
{
  "x": 1280,
  "y": 720,
  "viewportWidth": 1440,
  "viewportHeight": 900
}
```

如果窗口尺寸或缩放发生变化，恢复时重新执行边界约束。不得让桌宠出现在屏幕外。

双击桌宠或点击快捷面板中的“复位”按钮，将其移回右下角。

### 16.3 自动拖动（自动巡游）（已移除，2026-12-19）

> 简化后 `PersonaPet.vue` 去掉了自动巡游与边界避让：桌宠固定在角落初始位置，支持手动拖拽、位置记忆（`kaoyan.persona.pet.position.v1`）、窗口变化时夹回安全区、快捷面板“复位”按钮与“暂时隐藏”（`kaoyan.persona.pet.hidden.v1`）。本节以下为历史设计记录。

自动拖动在本功能中定义为“自动巡游”：桌宠在没有用户操作时，自动移动到另一个安全位置的轻量动画。它不等于无限制随机乱跑。

#### 服务端开关

`PersonaSettings.autoMoveEnabled` 控制是否启用自动巡游，默认 `true`。

用户关闭后：

- 立即取消正在执行的自动移动。
- 清除下一次自动移动定时器。
- 手动拖动仍然可用。
- 刷新后从服务端读取关闭状态，不重新开启。

用户重新开启后，至少等待 8 秒才安排第一次移动，避免刚关闭又立刻移动。

#### 运行前置条件

只有同时满足以下条件才允许自动移动：

1. `autoMoveEnabled === true`。
2. 页面宽度大于 `768px`。
3. 桌宠处于收起态。
4. 当前没有打开桌宠展开面板。
5. 没有 Element Plus 弹窗、抽屉、下拉层或遮罩。
6. 当前焦点不在输入框、文本域、可编辑区域或按钮上。
7. 当前不处于 `listening`、`thinking` 或 `speaking`。
8. 用户最近 20 秒内没有点击、拖动、切换模式或完成打卡。
9. `document.visibilityState === 'visible'`。
10. 用户没有启用 `prefers-reduced-motion: reduce`。

任一条件不满足时，桌宠停留在当前安全位置，不排队堆积多个移动任务。

#### 首次和后续间隔

- 页面首次进入后，等待随机 `8～15s` 尝试第一次移动。
- 后续每次间隔随机 `60～120s`。
- 使用单次 `setTimeout`，每次移动结束或取消后重新安排，禁止使用固定 `setInterval`。
- 路由切换时取消旧定时器并重新计算安全区域。

#### 自动目标点选择

不建议完全随机选择整个页面。采用“安全候选点”策略：

1. 根据当前视口计算可移动矩形。
2. 生成最多 8 个候选点，优先分布在右侧和底部周边。
3. 排除与当前点距离小于 `80px` 的候选点。
4. 排除与当前焦点元素外扩 `24px` 后相交的候选点。
5. 排除与带 `data-persona-avoid` 属性元素相交的候选点。
6. 排除与可见的 `.el-overlay`、`.el-dialog`、`.el-drawer` 相交的候选点。
7. 在剩余候选点中随机选择一个。
8. 如果没有安全候选点，本次不移动。

候选点必须让桌宠完整包含在视口内，不能让桌宠只露出一部分。

建议在聊天输入框、学习设置保存栏、模考作答区和页面主要操作按钮上增加：

```html
data-persona-avoid
```

自动巡游不能依赖视觉估计做碰撞判断，必须使用 `getBoundingClientRect()` 的实际矩形。

#### 移动动画

1. 进入 `moving` 状态。
2. 记录旧坐标和目标坐标。
3. 每次移动生成唯一 `motionId`，后续异步回调和事件必须校验该 ID，忽略过期的 `transitionend`。
4. 打开 `transform` 过渡，时长 `900～1600ms`。
5. 缓动使用 `cubic-bezier(0.22, 1, 0.36, 1)`。
6. 父容器在移动时可增加轻微上下浮动，但 `translate3d` 的坐标必须保持在安全区内。
7. 监听 `transitionend`，同时设置 `duration + 300ms` 的兜底 timer。
8. 到达目标后写入 `localStorage`，状态恢复 `idle`，再安排下一次移动。
9. 动画被中断时，以当前实际位置为准重新执行边界约束，不能写回未到达的目标坐标。

移动距离限制为当前可用区域宽高的 `25%` 以内；单次动画超过 `1600ms` 不再延长。

#### 暂停和中断

以下动作必须立即暂停自动巡游，并取消尚未完成的移动：

- 用户按下桌宠。
- 用户打开通知抽屉或任意弹窗。
- 输入框获得焦点。
- 用户切换模式。
- 用户开始打卡或语音识别。
- AI 开始思考或播放语音。
- 页面切换到后台。
- 路由离开当前页面。
- 用户关闭 `autoMoveEnabled`。

手动拖动或点击桌宠后，至少暂停 `20s`，之后重新满足条件才可再次自动移动。

#### 移动端和减弱动画

- 宽度小于等于 `768px`：禁止自动巡游，桌宠固定右下角。
- 触摸设备：允许手动拖动，但不自动移动。
- `prefers-reduced-motion: reduce`：禁止自动巡游，保留无动画的状态切换。
- 用户可在完整 `/persona` 页面和桌宠展开面板中关闭自动巡游。

#### 调试与演示

自动移动首次等待 8 秒以上会影响课堂演示。开发环境在快捷面板中提供“立即巡游一次”按钮：

- 只在 `import.meta.env.DEV` 或显式演示开关下显示。
- 仍执行相同的安全候选点、边界和暂停规则。
- 不能通过该按钮绕过 `autoMoveEnabled`。
- 生产构建不显示该按钮。

#### petMotion.ts 推荐接口

将纯计算与 DOM 动画分开。至少实现：

```ts
export interface PetPoint { x: number; y: number }

export interface PetMotionContext {
  viewportWidth: number
  viewportHeight: number
  petWidth: number
  petHeight: number
  pageMargin: number
  headerHeight: number
  sidebarWidth: number
  current: PetPoint
  avoidRects: DOMRect[]
  reducedMotion: boolean
  pageVisible: boolean
  mobile: boolean
  autoMoveEnabled: boolean
  expanded: boolean
  busy: boolean
}

export function clampPetPosition(
  point: PetPoint,
  context: PetMotionContext
): PetPoint

export function buildSafeCandidates(
  context: PetMotionContext
): PetPoint[]

export function chooseAutoTarget(
  context: PetMotionContext
): PetPoint | null

export function canAutoMove(context: PetMotionContext): boolean
```

`petMotion.ts` 不应直接依赖 Pinia。组件把 Store 数据转换成 `PetMotionContext`，更容易单元测试。

#### 状态机

```text
idle
  ├─ 自动条件成立 → moving
  ├─ pointerdown 超过阈值 → dragging
  ├─ 展开/输入/弹窗/AI活动 → paused
  └─ autoMoveEnabled=false → paused

moving
  ├─ 到达目标 → idle
  ├─ 用户操作/弹窗/路由变化 → paused
  └─ 动画异常兜底 → idle

dragging
  ├─ pointerup → idle，并暂停自动移动 20 秒
  └─ pointercancel → idle，并执行边界约束

paused
  ├─ 条件恢复且等待满 20 秒 → idle
  └─ 用户手动拖动 → dragging
```

#### 组件生命周期与清理

`PersonaPet.vue` 挂载时：

1. 从 `localStorage` 恢复位置并调用 `clampPetPosition`。
2. 监听 `resize`、`orientationchange`、`visibilitychange`。
3. 监听 `focusin`、`focusout`，判断当前焦点是否属于输入区域。
4. 监听全局抽屉/弹窗可见状态；如项目没有统一状态，可使用 `MutationObserver` 观察 `.el-overlay` 的出现和移除。
5. 启动一次性的自动巡游定时器。

`PersonaPet.vue` 卸载时必须：

- 清理所有 `setTimeout`。
- 清理 `transitionend` 监听和兜底 timer。
- 清理 `resize`、`orientationchange`、`visibilitychange`、`focusin`、`focusout` 监听。
- 断开 `MutationObserver`。
- 释放 pointer capture。
- 取消正在执行的自动移动。

不能只清理自动定时器而留下 resize 或 observer，否则频繁切换登录态会产生内存泄漏。

#### 需要接入的现有组件

至少在这些位置增加 `data-persona-avoid`：

- `frontend/src/features/chat/components/ChatComposer.vue` 根节点。
- `frontend/src/features/settings/StudySettingsPage.vue` 底部保存栏。
- `frontend/src/features/studyplan/StudyPlanPage.vue` 的主操作区。
- 后续模考的作答区和提交按钮。

如果页面尚未加该属性，自动目标点仍需排除焦点元素和可见弹层；不能因为没有标记就允许桌宠覆盖用户正在操作的控件。

### 16.4 桌宠行为规则

1. 所有学生端主页面默认显示。
2. `/persona` 页面隐藏。
3. 打开 Element Plus 全局弹窗、通知抽屉时，桌宠降低层级或被暂时隐藏，不能遮挡操作。
4. 滚轮滚动时位置固定，不跟随文档内容移动。
5. 当今日有逾期任务时显示红点；没有提醒时不使用持续抖动。
6. 到达学习提醒时间时，只显示气泡和红点；只有设置允许且页面可见时才朗读。
7. 点击快捷问题后进入 `/chat`，只填入草稿，不自动发送。
8. 手机端默认收起，避免遮挡提交按钮和底部输入框。
9. 用户发送消息后桌宠进入 `thinking`，回答完成并朗读时进入 `speaking`。
10. 用户点击“暂时隐藏”后，本次浏览器保存隐藏状态；侧栏入口仍可进入完整页。

### 16.5 与聊天页的关系

聊天页不再额外添加一个顶部数字人，复用全局 `PersonaPet`，避免同一页面出现两个桌宠。AI 生成时进入 `thinking`；TTS 播放时进入 `speaking`（原“语音识别时进入 `listening`”已随语音输入移除）。

### 16.6 朗读按钮

修改 `ChatMessageItem.vue`，仅助手消息显示“朗读/停止”图标按钮。

交互：

- 点击朗读该条回答。
- 正在朗读时按钮变成停止。
- 同一时间只允许一条消息朗读。
- 失败消息和空白消息不显示按钮。

### 16.7 状态映射

```text
chat.sending = true             → thinking
speechSynthesis 正在播放          → speaking
其他                              → idle
```

如果多个状态同时成立，优先级：

```text
speaking > thinking > idle
```

（`listening` 状态已随语音输入于 2026-12-19 移除。）

## 17. Mock 数据（已移除，2026-12-19）

> 前端已删除 `mock/persona.mock.ts` 与所有 mock 分支，始终调用成员 A 的真实接口；以下为历史设计记录。

成员 A 接口未完成时，准备：

```text
frontend/src/features/persona/mock/persona.mock.ts
```

覆盖：

- 三种模式和各自问候。
- 未打卡。
- 已打卡。
- 自动巡游开启和关闭两种设置。
- 自动候选点被输入框完全阻挡、无法移动的场景。
- 今日 3 个任务，1 个完成，1 个逾期。
- 接口错误。
- 空任务。

Mock 只用于并行开发和状态演示，最终验收必须关闭 Mock，使用真实接口。

## 18. 错误和空态

必须实现：

| 场景 | 页面行为 |
| --- | --- |
| `persona:view` 无权限 | 路由跳 403，菜单不显示 |
| overview 加载失败 | 保留页面骨架，显示重试 |
| 设置保存失败 | 恢复旧模式，提示失败 |
| 打卡失败 | 弹窗不关闭，保留用户输入 |
| 语音合成不支持 | 隐藏朗读按钮，显示文字提示 |
| 任务为空 | 显示去学习计划入口 |
| 网络断开 | 数字人仍可切换到本地 idle，数据区域显示离线 |
| 桌宠遮挡控件 | 自动缩小或允许用户隐藏 |
| 完整页打开 | 隐藏全局桌宠，防止重复展示 |
| 窗口缩小或缩放 | 立即把桌宠夹回安全区域 |

> 2026-12-19：原表中「语音识别不支持」「麦克风权限拒绝」「自动目标点全被遮挡」「自动巡游中打开弹窗」「自动巡游开关保存失败」5 行已随对应功能移除。

## 19. 前端测试

至少覆盖（2026-12-19 与当前实现同步，共 2 个测试文件）：

1. 枚举归一：后端大写与文档写法都能接受并统一成小写，非法值回退默认不抛错（`persona.api.spec.ts`）。
2. `adaptSettings` 按 `PersonaSettingsVO` 解析并忽略已废弃的 `autoMoveEnabled`/`avatarStyle`，语速越界夹到 0.70~1.30（`persona.api.spec.ts`）。
3. `adaptOverview` / `adaptCheckinResult` 缺失字段兜底；打卡请求体为 camelCase、mood 大写、空字段不下发（`persona.api.spec.ts`）。
4. `stripForSpeech` 清理代码块、公式、链接、标题、引用与强调标记（`speech.spec.ts`）。
5. `isSpeechSynthesisSupported` 不支持时返回 false，`speakText` 不抛错并走 `onError`（`speech.spec.ts`）。
6. `speakText` 朗读前先取消上一段、超长文本截断、空白内容不朗读、`stopSpeaking` 无 API 时不抛错（`speech.spec.ts`）。
7. 提醒配置表：只有配置表里的通知类型驱动桌宠，每日计划只弹气泡不自动朗读，重复提醒不重复念（`speech.spec.ts`）。
8. 自动朗读条件：语音开 + 自动朗读开 + 浏览器支持 + 页面可见 + 空闲时才允许（`speech.spec.ts`）。
9. 全局朗读状态：同一时间只标记一条消息为正在朗读（`speech.spec.ts`）。

> 原 24 条清单中的语音识别、自动巡游、口型联动相关条目及 `petMotion.spec.ts` 已随 2026-12-19 简化删除（`PersonaPage.spec.ts` 也不在当前测试目录中）。原 `persona.copy.spec.ts`（4 条纯文案/常量断言）因不涉及业务逻辑已删除。

执行：

```powershell
cd frontend
npm test
npm run build
```

## 20. 视觉和响应式验收

桌面端 1440px：

- 数字人、对话气泡、模式选择、打卡信息同时可见。
- 页面不出现第三条竖向滚动条。

平板 768px：

- 左右栏改为上下布局。
- 模式卡可横向滚动或两列换行。

手机 375px：

- 大号数字人不遮挡主要按钮。
- 模式三选一完整可点击。
- 打卡表单宽度不溢出。
- 输入框与发送按钮不重叠（语音识别已移除，不再有麦克风按钮）。

动画必须可有可无：关闭动画后所有内容仍然可理解。

## 21. 与成员 A 的联调顺序

1. 先接 `GET /persona/settings`，确认枚举和字段。
2. 再接 `PUT /persona/settings`，验证持久化。
3. 接 `GET /persona/overview`，使用真实问候和统计。
4. 接打卡接口。
5. 在聊天中切换模式，验证后端回答风格真的变化。
6. 最后接自动朗读（语音输入已于 2026-12-19 移除）。

不要等所有页面做完才第一次请求后端。每接完一个接口就做一次刷新和重新登录验证。

## 22. 完成标准

成员 B 完成必须同时满足（2026-12-19 简化后口径）：

- `/persona` 路由、菜单和权限正确。
- 三种模式视觉、文案和接口都不同。
- 设置、打卡刷新后仍生效。
- 今日任务和连续打卡使用真实接口数据。
- 数字人能显示 idle、thinking、speaking 状态（无 listening）。
- 支持浏览器朗读 AI 回答，并可停止；不支持语音合成时隐藏朗读按钮并降级为文字。
- 自动朗读不会重复，也不会朗读历史消息。
- 学生端主要页面显示同一个全局悬浮桌宠，路由切换时不重建。
- 完整 `/persona` 页面自动隐藏桌宠，避免重复展示。
- 聊天页与桌宠联动思考、说话状态。
- 桌宠支持手动拖动、位置记忆、越界纠正、快捷面板“复位”与“暂时隐藏”（无自动巡游）。
- 形象为内联 SVG + CSS 状态动画，不依赖 Live2D / pixi.js / 外部模型资源。
- 交互为文字输入 + TTS 朗读，无语音识别与麦克风权限逻辑。
- 错误态、空态、无权限和移动端完整。
- `npm test` 与 `npm run build` 通过。
- 前端无 Mock 层，始终使用成员 A 的真实后端完成演示。

## 23. 演示脚本

联调完成后按以下顺序演示：

1. 登录学生账号，从菜单进入“AI 伴学”。
2. 查看当前温柔模式问候。
3. 切换到学霸模式，确认视觉、问候和语速变化。
4. 点击“朗读问候”，数字人进入说话状态（嘴型开合动画）。
5. 完成今日打卡，填写状态和 75 分钟学习时间。
6. 刷新页面，确认模式和打卡仍然存在。
7. 进入 AI 答疑，问“我数学一直学不会，很焦虑”。
8. 确认回答是学霸风格的训练建议；回答完成后数字人按设置自动朗读，点击“朗读/停止朗读”可手动控制。
9. 返回学习计划页，确认右下角仍有同一个桌宠，且显示今日任务和逾期红点。
10. 手动把桌宠拖到页面中部，刷新后确认位置恢复。
11. 点击桌宠快捷面板的“暂时隐藏”，刷新后确认仍保持隐藏；菜单入口仍可打开完整页。
12. 进入完整 AI 伴学页，确认右下角悬浮桌宠自动隐藏。

该脚本全部通过后，AI 数字人模块才算完成。
