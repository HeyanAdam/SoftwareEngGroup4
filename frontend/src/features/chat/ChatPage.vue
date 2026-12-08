<template>
  <div class="chat-page">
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
            v-if="!isWide && canRecommendation"
            size="small"
            plain
            type="primary"
            class="chat-page__coach-btn"
            data-test="open-coach-drawer"
            @click="coachDrawerVisible = true"
          >
            AI 建议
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

      <div ref="scrollRef" v-loading="chat.loadingMessages" class="chat-page__messages">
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
      </div>

      <ChatComposer
        v-model="draft"
        :sending="chat.sending"
        :disabled="chat.status === 'closed'"
        :kb-id="chat.selectedKbId"
        @send="handleSend"
        @stop="chat.stop"
      />
    </section>

    <!-- 宽屏第三栏：答疑侧实时推荐。回答完成前只显示等待态，不显示上一条回答的推荐 -->
    <aside v-if="isWide && canRecommendation" class="chat-page__coach" data-test="chat-coach-aside">
      <ChatCoachRail :assistant-message-id="coachMessageId" />
    </aside>

    <!-- 窄屏：同一份推荐换抽屉展示 -->
    <el-drawer
      v-model="coachDrawerVisible"
      title="AI 接着学"
      direction="rtl"
      :size="coachDrawerSize"
      class="chat-page__coach-drawer"
    >
      <ChatCoachRail :assistant-message-id="coachMessageId" compact />
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { getChatPort, setChatPort, useChatStore } from '../../app/stores/chat'
import { usePersonaStore } from '../../app/stores/persona'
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
import { createRealtimeChatClient } from './realtimeClient'
import {
  attachCoachRealtime,
  coachContextId,
  coachItems,
  loadCoachForMessage,
  markCoachWaiting,
  resetCoachForConversation,
  shouldTriggerRecommendation,
} from './chatCoach'
import type { ChatViewMessage } from './types'

const chat = useChatStore()
const personaStore = usePersonaStore()
const { hasPermission } = usePermission()
const canRecommendation = computed(() => hasPermission(PERMISSIONS.RECOMMENDATION_VIEW))

const draft = ref('')
const scrollRef = ref<HTMLDivElement | null>(null)

/** 从 AI 伴学页或桌宠快捷问题跳进来时只填草稿，不自动发送 */
const incomingPrompt = personaStore.consumePendingPrompt()
if (incomingPrompt) draft.value = incomingPrompt

/**
 * 数字人状态联动：发送即 thinking；朗读由消息组件自己置 speaking；
 * 优先级 speaking > listening > thinking，所以只在当前是 idle 时切 thinking。
 */
watch(
  () => chat.sending,
  (sending) => {
    if (sending) {
      if (personaStore.speechState === 'idle') personaStore.setSpeechState('thinking')
      return
    }
    if (personaStore.speechState === 'thinking') personaStore.setSpeechState('idle')
  },
)

/** 宽屏断点：≥900 出第三栏推荐（960~1180 收窄为 280px），<900 改为顶部按钮 + 抽屉 */
const WIDE_BREAKPOINT = 900
const isWide = ref(typeof window !== 'undefined' && window.innerWidth >= WIDE_BREAKPOINT)
const coachDrawerVisible = ref(false)
/** 抽屉宽度：桌面 400px，手机 92%（指南第 15 章） */
const coachDrawerSize = ref('400px')
/** 当前已经完成的助手消息 ID；推荐只允许绑定这个上下文 */
const coachMessageId = ref<number | null>(null)

function syncViewport(): void {
  isWide.value = window.innerWidth >= WIDE_BREAKPOINT
  coachDrawerSize.value = window.innerWidth < 600 ? '92%' : '400px'
}

onMounted(async () => {
  syncViewport()
  window.addEventListener('resize', syncViewport)
  // 已登录走真实链路；未登录（如直接打开演示页）继续用 C-1 的 mock
  if (localStorage.getItem(TOKEN_STORAGE_KEY) && getChatPort().kind !== 'realtime') {
    setChatPort(createRealtimeChatClient())
  }
  await chat.init()
  // Chat Store 已经 connect 过同一个 port；再挂一个监听只收推荐/计划推送
  attachCoachRealtime(getChatPort())
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', syncViewport)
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

async function scrollToBottom(): Promise<void> {
  await nextTick()
  const container = scrollRef.value
  if (container) container.scrollTop = container.scrollHeight
}

watch(
  () => chat.messages.reduce((total, item) => total + item.content.length, 0),
  () => {
    void scrollToBottom()
  },
)

watch(
  () => chat.activeConversationId,
  () => {
    void scrollToBottom()
  },
)

/**
 * 已触发过推荐的那条助手消息签名（localId:serverId）。
 * 只用于避免同一条回答被重复触发；不再用“历史是否加载完成”拦住新回答。
 */
let lastCoachSignature = ''

/**
 * 一条助手回答完成才触发 MESSAGE 级推荐：
 * - 只看最后一条消息，且必须是 assistant；
 * - status === 'completed' 且 serverId 存在（delta 阶段 status 还是 streaming，绝不会命中）；
 * - 同一个 localId:serverId 只触发一次。
 */
const completedAssistantSignature = computed(() => {
  const last = chat.messages[chat.messages.length - 1]
  if (!last || last.role !== 'assistant') return ''
  if (last.status !== 'completed' || !last.serverId) return ''
  return `${last.localId}:${last.serverId}`
})

/** 当前最后一条已完成回答的推荐入口；新回答和历史会话共用这一条路径 */
function triggerCoachForLastMessage(): void {
  const signature = completedAssistantSignature.value
  if (!signature || !canRecommendation.value) return
  const last = chat.messages[chat.messages.length - 1]
  if (!last?.serverId) return
  // 同一个上下文已经加载/加载中，避免历史加载和新回答 watcher 各请求一次
  if (coachContextId.value === last.serverId && coachItems.value.length) return
  if (!shouldTriggerRecommendation(last, lastCoachSignature)) return
  lastCoachSignature = signature
  coachMessageId.value = last.serverId
  void loadCoachForMessage(last.serverId)
}

watch(completedAssistantSignature, () => {
  triggerCoachForLastMessage()
})

/** 开始发送 / 重试：立刻清掉旧推荐，进入等待态，回答完成前不显示任何建议 */
watch(
  () => chat.sending,
  (sending) => {
    if (!sending) return
    coachMessageId.value = null
    markCoachWaiting()
  },
)

/** 切换会话：先清空旧推荐，消息加载完成后再恢复最后一条回答的推荐 */
watch(
  () => chat.activeConversationId,
  () => {
    lastCoachSignature = ''
    coachMessageId.value = null
    resetCoachForConversation()
  },
)

/**
 * 历史消息加载完成后，只为最后一条已完成回答拉一次推荐。
 * 新回答由 completedAssistantSignature 触发，两条路径共用 triggerCoachForLastMessage()，
 * 用 coachContextId 去重，不会重复请求。
 */
watch(
  () => chat.loadingMessages,
  (loading) => {
    if (loading) return
    if (!chat.activeConversationId && !chat.isDraftConversation) return
    const last = chat.messages[chat.messages.length - 1]
    if (last?.role === 'assistant' && last.status === 'completed') {
      coachMessageId.value = last.serverId ?? null
    }
    triggerCoachForLastMessage()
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
  coachMessageId.value = null
  markCoachWaiting()
  void chat.send(text)
}
</script>

<style scoped>
.chat-page {
  display: flex;
  gap: var(--app-space-4);
  height: calc(100vh - 100px);
  min-height: 460px;
}

.chat-page__aside {
  width: 260px;
  flex: 0 0 260px;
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
  flex: 0 0 320px;
  width: 320px;
  min-height: 0;
  overflow-y: auto;
  padding: var(--app-space-3);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: linear-gradient(
    180deg,
    var(--app-color-surface-soft) 0%,
    var(--app-color-surface) 60%
  );
}

.chat-page__coach-drawer :deep(.el-drawer__body) {
  padding: var(--app-space-3);
}

.chat-page__coach-btn {
  flex: none;
}

.chat-page__messages {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: var(--app-space-3);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-sm);
  background: var(--app-color-surface);
}

/* 900～1180：右栏收窄到 280，主区仍保持可读 */
@media (max-width: 1180px) {
  .chat-page__coach {
    flex-basis: 280px;
    width: 280px;
    padding: var(--app-space-2);
  }
}

/* 窄屏：会话列表移到上方，消息区占满；推荐改用顶部按钮 + 抽屉 */
@media (max-width: 900px) {
  .chat-page {
    flex-direction: column;
    height: auto;
  }

  .chat-page__aside {
    width: 100%;
    flex: none;
    height: 200px;
  }

  .chat-page__messages {
    min-height: 320px;
  }
}
</style>
