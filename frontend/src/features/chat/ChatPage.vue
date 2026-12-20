<template>
  <div
    ref="pageRoot"
    class="chat-page"
    :class="{
      'chat-page--stacked': isStacked,
      'chat-page--with-coach': isCoachWide && canRecommendation,
    }"
  >
    <aside class="chat-page__aside">
      <ChatConversationList
        :conversations="chat.conversations"
        :active-id="chat.activeConversationId"
        :loading="chat.loadingConversations"
        :creating-disabled="chat.sending"
        @select="handleSelect"
        @remove="handleRemove"
        @rename="handleRename"
        @create="handleCreate"
      />
    </aside>

    <section class="chat-page__main">
      <AppPageHeader title="AI 答疑" :description="`当前会话：${activeTitle}`">
        <template #actions>
          <AppStatusTag v-if="chat.dataMode === 'mock'" type="warning" effect="plain">
            演示数据（C-1）
          </AppStatusTag>
          <AppStatusTag :type="statusTag.type">{{ statusTag.text }}</AppStatusTag>
          <!-- 窄屏：推荐栏收进抽屉，用这个按钮打开（>=900 显示右栏，<900 用抽屉） -->
          <el-button
            v-if="!isCoachWide && canRecommendation"
            size="small"
            plain
            type="primary"
            class="chat-page__coach-btn"
            data-test="open-coach-drawer"
            @click="coachDrawerVisible = true"
          >
            小研建议
          </el-button>
        </template>
      </AppPageHeader>

      <el-alert
        v-if="chat.errorMessage"
        class="chat-page__alert"
        :title="chat.errorMessage"
        type="error"
        show-icon
        :closable="false"
      />

      <div class="chat-page__workspace">
        <div
          ref="scrollRef"
          v-loading="chat.loadingMessages"
          class="chat-page__messages"
          @scroll.passive="updateAtBottom"
        >
          <AppEmptyState
            v-if="!chat.messages.length && !chat.loadingMessages"
            title="开始提问"
            :description="emptyText"
          />
          <ChatMessageItem
            v-for="message in chat.messages"
            :key="message.localId"
            :message="message"
            :retry-target-id="retryTargetFor(message)"
            :retry-disabled="chat.sending"
            @retry="handleRetry"
          />
          <div ref="bottomAnchor" class="chat-page__bottom" aria-hidden="true"></div>
        </div>

        <!-- 用户向上翻历史时不打断阅读，给一个回到底部的入口 -->
        <button
          v-if="!atBottom"
          type="button"
          class="chat-page__to-latest"
          title="回到最新消息"
          @click="scrollToBottom(true)"
        >
          回到最新 ↓
        </button>

        <ChatComposer
          ref="composerRef"
          v-model="draft"
          :sending="chat.sending"
          :kb-id="chat.selectedKbId"
          @send="handleSend"
          @stop="chat.stop"
          @select-file="handleSelectFile"
          @select-doc="handleSelectDoc"
        />
      </div>
    </section>

    <el-dialog
      v-model="pickerVisible"
      title="图片搜题"
      width="min(760px, 94vw)"
      append-to-body
      destroy-on-close
      class="chat-page__picker-dialog"
    >
      <QuestionImagePicker
        v-if="pickerVisible"
        ref="pickerRef"
        :disabled="chat.sending || chat.status === 'closed'"
        @send="handleImageQuestionSend"
        @close="pickerVisible = false"
      />
    </el-dialog>

    <!-- 宽屏第三栏：答疑侧实时推荐。回答完成前只显示等待态，不显示上一条回答的推荐 -->
    <aside v-if="isCoachWide && canRecommendation" class="chat-page__coach" data-test="chat-coach-aside">
      <ChatCoachRail />
    </aside>

    <!-- 窄屏：同一份推荐换抽屉展示 -->
    <el-drawer
      v-model="coachDrawerVisible"
      title="学习画像推荐"
      direction="rtl"
      :size="coachDrawerSize"
      class="chat-page__coach-drawer"
    >
      <ChatCoachRail compact />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { getChatPort, setChatPort, useChatStore } from '../../app/stores/chat'
import { usePersonaStore } from '../../app/stores/persona'
import { maybeAutoReadAssistant } from '../persona/lib/speech'
import { TOKEN_STORAGE_KEY } from '../../shared/api/request'
import { usePermission } from '../../shared/utils/permission'
import { PERMISSIONS } from '../../shared/constants/permissions'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppStatusTag from '../../shared/components/AppStatusTag.vue'
import AppEmptyState from '../../shared/components/AppEmptyState.vue'
import ChatComposer from './components/ChatComposer.vue'
import ChatConversationList from './components/ChatConversationList.vue'
import ChatMessageItem from './components/ChatMessageItem.vue'
import ChatCoachRail from './components/ChatCoachRail.vue'
import QuestionImagePicker from './components/QuestionImagePicker.vue'
import { checkDocFile, parseQuestionFile } from './questionFile.api'
import { createRealtimeChatClient } from './realtimeClient'
import {
  attachCoachRealtime,
  loadRealtimeCoach,
} from './chatCoach'
import type { ChatViewMessage } from './types'

const chat = useChatStore()
const personaStore = usePersonaStore()
const { hasPermission } = usePermission()
const canRecommendation = computed(() => hasPermission(PERMISSIONS.RECOMMENDATION_VIEW))

const draft = ref('')
/** 拍照搜题面板：默认收起，点输入框左侧相机按钮展开 */
const pickerVisible = ref(false)
/** 识别面板实例：输入框里选好文件后直接喂给它，省一次点击 */
const pickerRef = ref<InstanceType<typeof QuestionImagePicker> | null>(null)
/** 输入框实例：文档解析时切按钮 loading */
const composerRef = ref<InstanceType<typeof ChatComposer> | null>(null)
const scrollRef = ref<HTMLDivElement | null>(null)
/** 底部锚点：消息区自身不可滚（高度被外层撑开）时，用它把整页带到底 */
const bottomAnchor = ref<HTMLDivElement | null>(null)
const pageRoot = ref<HTMLElement | null>(null)

// [精读] 所属任务：AI 数字人（聊天页接入点 1：草稿带入）。
// [精读] 链路：PersonaPage 快捷问题 / 低情绪“聊聊” / 桌宠快捷问题都会先 personaStore.openChatWithPrompt，再跳 /chat；这里在 setup 时 consumePendingPrompt() 取走并清空，只填进输入框草稿，不自动发送（发送仍由用户点）。
// [精读] 边界：只读一次（setup 执行一次），所以已停留在 /chat 时不会触发；搜索页“问 AI”走的是 URL query.q，这里不读，属于未接通项。
/** 从 AI 伴学页或桌宠快捷问题跳进来时只填草稿，不自动发送 */
const incomingPrompt = personaStore.consumePendingPrompt()
if (incomingPrompt) draft.value = incomingPrompt

/**
 * 数字人状态联动：发送即 thinking；朗读由消息组件自己置 speaking；
 * 优先级 speaking > thinking，所以只在当前是 idle 时切 thinking。
 */
// [精读] 所属任务：AI 数字人（聊天页接入点 2：speechState 驱动动画）。
// [精读] 发送中 → 只有当前 idle 才置 thinking（不动正在 speaking 的状态）；本轮结束 → thinking 复位 idle，等 nextTick 后找最新一条 status==='completed' 的助手消息交给 maybeAutoReadAssistant（内部做去重与五条件判断，不满足则什么都不发生）。
watch(
  () => chat.sending,
  (sending, wasSending) => {
    if (sending) {
      if (personaStore.speechState === 'idle') personaStore.setSpeechState('thinking')
      return
    }
    if (personaStore.speechState === 'thinking') personaStore.setSpeechState('idle')
    if (!wasSending) return
    void nextTick(() => {
      const latestAssistant = [...chat.messages]
        .reverse()
        .find((item) => item.role === 'assistant')
      if (latestAssistant?.status === 'completed') {
        maybeAutoReadAssistant(latestAssistant)
      }
    })
  },
)

/**
 * 断点按“聊天页自身可用宽度”计算，而不是浏览器窗口宽度。
 * 主布局固定侧栏后，窗口 1100px 时聊天区实际上只剩约 820px。
 */
const STACKED_BREAKPOINT = 900
const COACH_BREAKPOINT = 1160
const pageWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1440)
const isStacked = computed(() => pageWidth.value < STACKED_BREAKPOINT)
const isCoachWide = computed(() => pageWidth.value >= COACH_BREAKPOINT)
const coachDrawerVisible = ref(false)
/** 抽屉宽度：桌面 400px，手机 92%（指南第 15 章） */
const coachDrawerSize = ref('400px')
let resizeObserver: ResizeObserver | null = null
/** 端口状态监听解绑函数（组件卸载时释放，避免重复挂接） */
let disposePortStatus: (() => void) | null = null

function syncViewport(): void {
  pageWidth.value = pageRoot.value?.clientWidth || window.innerWidth
  coachDrawerSize.value = window.innerWidth < 600 ? '92%' : '400px'
}

onMounted(async () => {
  syncViewport()
  if (pageRoot.value && typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(syncViewport)
    resizeObserver.observe(pageRoot.value)
  }
  window.addEventListener('resize', syncViewport)
  // 已登录走真实链路；未登录（如直接打开演示页）继续用 C-1 的 mock
  if (localStorage.getItem(TOKEN_STORAGE_KEY) && getChatPort().kind !== 'realtime') {
    setChatPort(createRealtimeChatClient())
  }
  await chat.init()
  /**
   * 端口被 dispose（典型是 dev 热更新换掉 MainLayout）后会停在 closed，
   * 而且 Store 里的监听已被清空，表现就是输入框永远禁用、发不出消息。
   * 这里补一层自愈：一旦看到 closed 就重新 connect，把监听挂回去。
   */
  const port = getChatPort()
  if (port.kind === 'realtime') {
    disposePortStatus = port.onStatusChange?.((status) => {
      if (status === 'closed') {
        port.connect?.((message) => chat.handleServerMessage(message))
      }
    }) ?? null
  }
  // Chat Store 已经 connect 过同一个 port；再挂一个监听只收推荐/计划推送
  attachCoachRealtime(getChatPort())
  await loadRealtimeCoach()
  // 首次进入可能已有会话/消息（Store 跨路由保留），挂载后补一次强制到底
  void scrollToBottom(true)
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  resizeObserver = null
  window.removeEventListener('resize', syncViewport)
  disposePortStatus?.()
  disposePortStatus = null
})

/** 连接状态 → 顶部标签 */
const statusTag = computed<{ text: string; type: 'success' | 'warning' | 'info' | 'danger' }>(() => {
  switch (chat.status) {
    case 'connected':
      return { text: '在线', type: 'success' }
    case 'connecting':
      return { text: '连接中', type: 'warning' }
    case 'reconnecting':
      return { text: '重连中', type: 'warning' }
    case 'closed':
      return { text: '已关闭', type: 'danger' }
    default:
      return { text: '离线', type: 'info' }
  }
})

const activeTitle = computed(() => {
  if (chat.isDraftConversation) return '新会话（未发送）'
  const current = chat.conversations.find((item) => item.id === chat.activeConversationId)
  return current?.title || '新会话'
})

const emptyText = computed(() =>
  chat.isDraftConversation ? '这是新会话，直接在下方提问，发送后才会在服务端创建' : '选择左侧会话，或直接在下方提问',
)

/**
 * 重试需要复用「上一条用户消息」的 localId：
 * 用户消息自身失败/停止 → 用自己的；助手消息失败/停止 → 往前找最近一条用户消息。
 */
function retryTargetFor(message: ChatViewMessage): string {
  const retryableStatus = message.status === 'failed' || message.status === 'cancelled'
  if (message.role === 'user') return retryableStatus ? message.localId : ''
  if (!retryableStatus) return ''
  const index = chat.messages.findIndex((item) => item.localId === message.localId)
  for (let cursor = index - 1; cursor >= 0; cursor -= 1) {
    if (chat.messages[cursor].role === 'user') return chat.messages[cursor].localId
  }
  return ''
}

/** 判定“是否贴着底部”：留 80px 容差，避免流式增量把跟随打断 */
const NEAR_BOTTOM_PX = 80
const atBottom = ref(true)

function updateAtBottom(): void {
  const container = scrollRef.value
  if (!container) return
  atBottom.value = container.scrollHeight - container.scrollTop - container.clientHeight <= NEAR_BOTTOM_PX
}

/**
 * 滚到最新一条。
 * - 默认只在“本来就贴着底部”时跟随，用户向上翻历史时不强行拉回；
 * - force=true 用于发送、切会话、首次进入，必须落到最底部；
 * - 连续两帧再定位，等 Markdown 渲染完高度稳定。
 */
async function scrollToBottom(force = false): Promise<void> {
  if (!force && !atBottom.value) return
  await nextTick()
  const container = scrollRef.value
  if (!container) return
  const pin = (): void => {
    if (container.scrollHeight > container.clientHeight + 1) {
      container.scrollTop = container.scrollHeight
    } else {
      // 消息区没有内部滚动条（高度被外层撑开）时，把页面滚到底部锚点
      bottomAnchor.value?.scrollIntoView({ block: 'end' })
    }
    atBottom.value = true
  }
  pin()
  requestAnimationFrame(() => {
    pin()
    requestAnimationFrame(pin)
  })
}

watch(
  () => chat.messages.reduce((total, item) => total + item.content.length, 0),
  () => {
    void scrollToBottom()
  },
  { flush: 'post' },
)

/** 消息条数变化（发送、加载历史）也要跟随，长度监听在空消息时不会触发 */
watch(
  () => chat.messages.length,
  () => {
    void scrollToBottom()
  },
  { flush: 'post' },
)

watch(
  () => chat.activeConversationId,
  () => {
    atBottom.value = true
    void scrollToBottom(true)
  },
  { flush: 'post' },
)

/** 历史加载结束（含首屏）强制落到底部，避免打开会话时停在最上面 */
watch(
  () => chat.loadingMessages,
  (loading, wasLoading) => {
    if (wasLoading && !loading) {
      atBottom.value = true
      void scrollToBottom(true)
    }
  },
  { flush: 'post' },
)

/** 切换会话只重新读取用户级推荐池，画像推荐不会随会话丢失 */
watch(
  () => chat.activeConversationId,
  () => {
    void loadRealtimeCoach()
  },
)

function handleSelect(conversationId: number): void {
  void chat.selectConversation(conversationId)
}

function handleRemove(conversationId: number): void {
  void chat.removeConversation(conversationId)
}

function handleRename(conversationId: number, title: string): void {
  void chat.renameConversation(conversationId, title)
}

function handleCreate(): void {
  chat.startNewConversation()
}

function handleRetry(userLocalId: string): void {
  void chat.retry(userLocalId)
}

function handleSend(): void {
  const text = draft.value
  if (!text.trim() || chat.sending) return
  draft.value = ''
  // 发送一律回到底部：哪怕用户刚才在翻历史，也能立刻看到自己这句和回答
  atBottom.value = true
  void chat.send(text)
  void scrollToBottom(true)
}

/** 拍照搜题：识别结果确认后带 imageTaskId 走同一条流式答疑入口 */
function handleImageQuestionSend(payload: {
  imageTaskId: number
  fileId: number | null
  question: string
  askedQuestion: string
  previewUrl: string | null
}): void {
  if (chat.sending) return
  pickerVisible.value = false
  draft.value = ''
  atBottom.value = true
  void chat.send(payload.question, {
    imageTaskId: payload.imageTaskId,
    fileId: payload.fileId,
    previewUrl: payload.previewUrl,
    askedQuestion: payload.askedQuestion,
  })
  void scrollToBottom(true)
}

/** 输入框里选了本地图片：展开识别面板并把文件喂进去，不用再点一次 */
async function handleSelectFile(file: File): Promise<void> {
  if (chat.sending || chat.status === 'closed') return
  pickerVisible.value = true
  await nextTick()
  await nextTick()
  pickerRef.value?.acceptFile(file)
}

/**
 * “导入题目文档”用于试卷/题干文件：后端提取题干后填入输入框，
 * 由学生确认或修改后再发送。它不冒充“学习资料知识库上传”。
 */
async function handleSelectDoc(file: File): Promise<void> {
  if (chat.sending || chat.status === 'closed') return
  const invalid = checkDocFile(file)
  if (invalid) {
    ElMessage.error(invalid)
    return
  }
  composerRef.value?.setDocParsing(true)
  try {
    const result = await parseQuestionFile(file)
    draft.value = result.text
    await nextTick()
    if (result.truncated) {
      ElMessage.warning(`已读取《${result.fileName}》前 ${result.charCount} 字，请确认题干后发送`)
    } else {
      ElMessage.success(`已读取《${result.fileName}》，请确认题干后发送`)
    }
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '文档解析失败，请换个文件重试')
  } finally {
    composerRef.value?.setDocParsing(false)
  }
}
</script>

<style scoped>
.chat-page {
  display: flex;
  gap: 18px;
  height: calc(100vh - var(--app-topbar-height) - var(--app-page-gutter) * 2);
  min-height: 460px;
}

.chat-page__aside {
  width: 250px;
  flex: 0 0 250px;
  min-height: 0;
}

.chat-page__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-height: 0;
}

/* 纵向间距由父容器统一承担 */
.chat-page__main :deep(.app-page-header) {
  margin-bottom: 0;
}

/* 右栏实时推荐：和消息区等高、独立滚动，避免长建议把输入框顶下去 */
.chat-page__coach {
  flex: 0 0 350px;
  width: 350px;
  min-height: 0;
  overflow-y: auto;
  padding: var(--app-space-3);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: 22px;
  background: #ffffff;
  box-shadow: var(--app-shadow-card);
}

.chat-page__coach-drawer :deep(.el-drawer__body) {
  padding: var(--app-space-3);
}

.chat-page__coach-btn {
  flex: none;
}

.chat-page__workspace {
  position: relative;
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: 22px;
  background: #ffffff;
  box-shadow: var(--app-shadow-card);
}

/* 回到底部：悬浮在输入框上方，不遮挡消息正文 */
.chat-page__to-latest {
  position: absolute;
  right: 24px;
  bottom: 104px;
  z-index: 3;
  padding: 6px 14px;
  border: 1px solid color-mix(in srgb, var(--app-color-primary) 30%, #fff);
  border-radius: 999px;
  color: var(--app-color-primary-strong);
  font-size: 12px;
  line-height: 18px;
  background: rgb(255 255 255 / 96%);
  box-shadow: 0 6px 18px rgb(37 57 44 / 12%);
  cursor: pointer;
  transition:
    border-color var(--app-motion-fast) var(--app-ease-standard),
    background-color var(--app-motion-fast) var(--app-ease-standard);
}

.chat-page__to-latest:hover {
  border-color: var(--app-color-primary);
  background: #f4faf0;
}

/* 底部锚点：只占 1px，供 scrollIntoView 定位 */
.chat-page__bottom {
  height: 1px;
}

.chat-page__messages {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 20px;
  border: 0;
  border-radius: 0;
  background: #ffffff;
  box-shadow: none;
}

/* 聊天区实际宽度不足时，优先保证消息和输入框可读，推荐收进抽屉 */
.chat-page--with-coach .chat-page__coach {
  flex-basis: 340px;
  width: 340px;
  padding: var(--app-space-2);
}

.chat-page--stacked {
  flex-direction: column;
  height: auto;
  min-height: 0;
}

.chat-page--stacked .chat-page__aside {
  width: 100%;
  flex: none;
  height: 210px;
}

.chat-page--stacked .chat-page__messages {
  min-height: 340px;
}

@media (max-width: 768px) {
  .chat-page {
    height: auto;
    min-height: 0;
  }

  .chat-page__aside {
    width: 100%;
    flex: none;
    height: 210px;
  }

  .chat-page__messages {
    min-height: 340px;
  }
}
</style>
