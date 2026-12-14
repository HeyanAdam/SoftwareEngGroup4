<template>
  <div class="msg" :class="[`msg--${message.role}`, `msg--${message.status}`]">
    <div class="msg__head">
      <span class="msg__role">{{ message.role === 'user' ? '我' : 'AI 助手' }}</span>
      <el-tag v-if="statusTag" size="small" :type="statusTag.type" effect="plain">
        {{ statusTag.text }}
      </el-tag>
    </div>

    <div class="msg__body" :class="{ 'msg__body--md': message.role === 'assistant' }">
      <!-- 拍照搜题：题目原图缩略图，点击新窗口看大图 -->
      <div v-if="questionImages.length" class="msg__images">
        <a
          v-for="image in questionImages"
          :key="image.fileId"
          class="msg__image"
          :href="image.previewUrl ?? undefined"
          target="_blank"
          rel="noopener"
          title="查看原图"
        >
          <img :src="image.previewUrl ?? ''" alt="题目图片" loading="lazy" />
        </a>
      </div>
      <div v-if="message.role === 'assistant'" class="msg__content md" v-html="renderedHtml"></div>
      <span v-else class="msg__content">{{ message.content }}</span>
      <span v-if="message.status === 'streaming'" class="msg__cursor">▌</span>
    </div>

    <ChatReferenceList
      v-if="message.role === 'assistant' && message.references?.length"
      :references="message.references"
    />

    <!-- 朗读：只有助手、已完成、有内容的回答才显示；失败/空白消息不显示 -->
    <div v-if="canRead" class="msg__tools">
      <el-button link size="small" type="primary" @click="toggleRead">
        {{ reading ? '停止朗读' : '朗读' }}
      </el-button>
    </div>

    <!-- 失败：错误文案 + 重试 -->
    <div v-if="message.status === 'failed'" class="msg__footer">
      <span class="msg__error-text">{{ message.errorMessage || '生成失败' }}</span>
      <el-button
        v-if="retryTargetId"
        size="small"
        type="primary"
        plain
        :disabled="retryDisabled"
        @click="emit('retry', retryTargetId)"
      >
        重新生成
      </el-button>
    </div>

    <!-- 用户主动停止：中性态，不提示错误，但同样允许重新生成 -->
    <div v-else-if="message.status === 'cancelled'" class="msg__footer">
      <span class="msg__cancelled-text">已停止生成</span>
      <el-button
        v-if="retryTargetId"
        size="small"
        plain
        :disabled="retryDisabled"
        @click="emit('retry', retryTargetId)"
      >
        重新生成
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount } from 'vue'
import ChatReferenceList from './ChatReferenceList.vue'
import { renderChatMarkdown } from '../lib/markdown'
import 'katex/dist/katex.min.css'
import { usePersonaStore } from '../../../app/stores/persona'
import { emitMouthPulse } from '../../persona/lib/mouthBus'
import { isReading, markReading, readingLocalId } from '../../persona/lib/readingState'
import { isSpeechSynthesisSupported, speakText, stopSpeaking } from '../../persona/lib/speech'
import type { ChatViewMessage } from '../types'

interface Props {
  message: ChatViewMessage
  /** 失败/停止后重试要复用的用户消息 localId（保证 clientMessageId 不变） */
  retryTargetId?: string
  /** 正在生成时禁用重试，避免并发 */
  retryDisabled?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  retryTargetId: '',
  retryDisabled: false,
})

const emit = defineEmits<{
  retry: [userLocalId: string]
}>()

/** 助手消息：Markdown + 公式渲染为 HTML；用户消息保持纯文本 */
const renderedHtml = computed(() =>
  props.message.role === 'assistant' ? renderChatMarkdown(props.message.content) : '',
)

/** 用户消息上的题目图片（后端历史恢复与本地即时插入形状一致） */
const questionImages = computed(() =>
  (props.message.attachments ?? []).filter(
    (item) => item.type === 'QUESTION_IMAGE' && !!item.previewUrl,
  ),
)

/** 状态标签：completed 不展示标签，streaming 用动画光标代替 */
const statusTag = computed<
  { text: string; type: 'info' | 'success' | 'warning' | 'danger' } | null
>(() => {
  switch (props.message.status) {
    case 'queued':
      return { text: '排队中', type: 'info' }
    case 'sending':
      return { text: '已送达', type: 'info' }
    case 'streaming':
      return { text: '生成中', type: 'warning' }
    case 'cancelled':
      return { text: '已停止', type: 'info' }
    case 'failed':
      return { text: '失败', type: 'danger' }
    default:
      return null
  }
})

/* ── 朗读 ──
 * 状态映射：speechSynthesis 播放中 → speaking，结束时回 idle。
 * 口型靠 onBoundary 打脉冲；Safari 没有该事件时由 runtime 走合成开合。
 */
const personaStore = usePersonaStore()
const ttsSupported = isSpeechSynthesisSupported()

const reading = computed(() => isReading(props.message.localId))

const canRead = computed(
  () =>
    props.message.role === 'assistant'
    && props.message.status === 'completed'
    && props.message.content.trim().length > 0
    && ttsSupported
    && (personaStore.settings?.voiceEnabled ?? true),
)

function toggleRead(): void {
  if (reading.value) {
    stopSpeaking()
    markReading(null)
    personaStore.setSpeechState('idle')
    return
  }
  // 换一条朗读前先把上一条停掉，避免重叠
  stopSpeaking()
  markReading(props.message.localId)
  speakText(props.message.content, {
    rate: personaStore.settings?.speechRate ?? 0.95,
    onStart: () => personaStore.setSpeechState('speaking'),
    onBoundary: emitMouthPulse,
    onEnd: () => {
      if (readingLocalId.value === props.message.localId) markReading(null)
      personaStore.setSpeechState('idle')
    },
    onError: () => {
      markReading(null)
      personaStore.setSpeechState('idle')
    },
  })
}

onBeforeUnmount(() => {
  // 组件销毁时若是自己在读，必须停掉，否则声音会继续播已卸载的消息
  if (reading.value) {
    stopSpeaking()
    markReading(null)
    personaStore.setSpeechState('idle')
  }
})
</script>

<style scoped>
.msg {
  display: flex;
  flex-direction: column;
  margin-bottom: 16px;
}

.msg--user {
  align-items: flex-end;
}

.msg--assistant {
  align-items: flex-start;
}

.msg__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}

.msg__role {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.msg__body {
  max-width: 78%;
  padding: 10px 12px;
  border-radius: 18px;
  font-size: 14px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}

/* 题目图片缩略图：放在用户气泡里，不撑破 78% 宽度 */
.msg__images {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}

.msg__image {
  display: block;
  width: 132px;
  height: 132px;
  overflow: hidden;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.16);
  box-shadow: 0 0 0 1px rgba(255, 255, 255, 0.28) inset;
}

.msg__image img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.msg--user .msg__body {
  background: var(--app-gradient-primary);
  color: #fff;
  border-bottom-right-radius: 5px;
  box-shadow: 0 8px 18px rgb(73 124 78 / 18%);
}

.msg--assistant .msg__body {
  background: #ffffff;
  color: var(--el-text-color-primary);
  border: 1px solid #e1ecd8;
  border-bottom-left-radius: 5px;
  box-shadow: 0 7px 18px rgb(81 110 75 / 7%);
}

.msg--failed .msg__body {
  border: 1px dashed var(--el-color-danger-light-5);
}

.msg--cancelled .msg__body {
  border: 1px dashed var(--el-border-color);
}

.msg__content {
  vertical-align: baseline;
}

/* 助手消息：Markdown 排版，关闭纯文本的 pre-wrap 换行 */
.msg__body--md {
  white-space: normal;
}

.md :deep(p) {
  margin: 0 0 8px;
}

.md :deep(p:last-child) {
  margin-bottom: 0;
}

.md :deep(h1),
.md :deep(h2),
.md :deep(h3),
.md :deep(h4) {
  margin: 10px 0 6px;
  font-weight: 600;
  line-height: 1.4;
}

.md :deep(h1) { font-size: 17px; }
.md :deep(h2) { font-size: 16px; }
.md :deep(h3) { font-size: 15px; }
.md :deep(h4) { font-size: 14px; }

.md :deep(ul),
.md :deep(ol) {
  margin: 4px 0 8px;
  padding-left: 22px;
}

.md :deep(li) {
  margin: 4px 0;
}

.md :deep(code) {
  padding: 1px 4px;
  border-radius: 4px;
  background: var(--el-fill-color);
  font-size: 13px;
}

.md :deep(pre) {
  margin: 8px 0;
  padding: 10px 12px;
  border-radius: 6px;
  background: var(--el-fill-color);
  overflow-x: auto;
}

.md :deep(pre code) {
  padding: 0;
  background: none;
}

.md :deep(blockquote) {
  margin: 8px 0;
  padding-left: 10px;
  border-left: 3px solid var(--el-border-color);
  color: var(--el-text-color-secondary);
}

.md :deep(.katex-display) {
  margin: 10px 0;
  overflow-x: auto;
  overflow-y: hidden;
}

.md :deep(a) {
  color: var(--el-color-primary);
}

.md :deep(strong) {
  font-weight: 600;
}

.msg__cursor {
  display: inline-block;
  margin-left: 2px;
  color: var(--el-color-primary);
  animation: blink 1s step-end infinite;
}

@keyframes blink {
  0%,
  100% {
    opacity: 1;
  }

  50% {
    opacity: 0;
  }
}

.msg__footer {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 6px;
  max-width: 78%;
}

.msg__tools {
  display: flex;
  gap: 8px;
  margin-top: 2px;
  padding-left: 2px;
}

.msg__error-text {
  font-size: 12px;
  color: var(--el-color-danger);
}

.msg__cancelled-text {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>

