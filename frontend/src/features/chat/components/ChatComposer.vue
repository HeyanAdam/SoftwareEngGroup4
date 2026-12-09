<template>
  <div class="composer" data-persona-avoid>
    <div class="composer__toolbar">
      <el-select
        :model-value="kbId ?? undefined"
        placeholder="知识库范围（暂未开放）"
        size="small"
        disabled
        class="composer__kb"
      >
        <el-option label="全部知识库" :value="0" />
      </el-select>
      <span class="composer__hint">Enter 发送 · Shift + Enter 换行</span>
    </div>

    <el-input
      :model-value="modelValue"
      type="textarea"
      :autosize="{ minRows: 2, maxRows: 5 }"
      resize="none"
      maxlength="2000"
      show-word-limit
      placeholder="输入你的问题，例如：线性表的链式存储为什么更适合频繁插入？"
      :disabled="disabled"
      @update:model-value="onInput"
      @keydown="onKeydown"
    />

    <div class="composer__actions">
      <!-- 语音输入：浏览器不支持时整个按钮不渲染，不留一个永远失败的入口 -->
      <el-button
        v-if="recognitionSupported"
        class="composer__mic"
        :class="{ 'composer__mic--active': recognizing }"
        :type="recognizing ? 'danger' : 'default'"
        plain
        :disabled="disabled"
        @click="toggleRecognition"
      >
        {{ recognizing ? '停止' : '语音' }}
      </el-button>
      <span v-if="recognizing" class="composer__listening">正在听…</span>
      <el-button v-if="!sending" type="primary" :disabled="disabled || !modelValue.trim()" @click="emit('send')">
        发送
      </el-button>
      <el-button v-else type="danger" plain @click="emit('stop')">停止生成</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { usePersonaStore } from '../../../app/stores/persona'
import { createRecognizer, isSpeechRecognitionSupported } from '../../persona/lib/speech'

interface Props {
  /** 输入框内容（v-model:modelValue） */
  modelValue: string
  /** 是否正在生成回答 */
  sending: boolean
  /** 连接断开等场景整体禁用 */
  disabled?: boolean
  /** 知识库范围，C-1 固定 null */
  kbId?: number | null
}

const props = withDefaults(defineProps<Props>(), {
  disabled: false,
  kbId: null,
})

const emit = defineEmits<{
  'update:modelValue': [value: string]
  send: []
  stop: []
}>()

function onInput(value: string): void {
  emit('update:modelValue', value)
}

/* ── 语音输入 ──
 * 规则：
 * 1. 中间结果实时填进输入框，最终结果保留；
 * 2. 不自动发送，用户确认后自己按发送；
 * 3. 开始识别把数字人切成 listening，结束/失败/取消一律回 idle；
 * 4. 权限被拒绝只提示一次（识别器自身不会循环申请）。
 */
const personaStore = usePersonaStore()
const recognitionSupported = isSpeechRecognitionSupported()
const recognizing = ref(false)
/** 开始识别前的草稿，取消时恢复 */
let draftBeforeRecognize = ''

const recognizer = createRecognizer({
  onInterim: (text) => {
    emit('update:modelValue', `${draftBeforeRecognize}${text}`.slice(0, 2000))
  },
  onFinal: (text) => {
    emit('update:modelValue', `${draftBeforeRecognize}${text}`.slice(0, 2000))
  },
  onError: (message) => {
    ElMessage.warning(message)
  },
  onEnd: () => {
    recognizing.value = false
    personaStore.setSpeechState('idle')
  },
})

function toggleRecognition(): void {
  if (recognizing.value) {
    // 用户主动停止：保留已识别内容
    recognizer.stop()
    return
  }
  draftBeforeRecognize = props.modelValue
  if (!recognizer.start()) {
    ElMessage.warning('语音识别启动失败，请稍后再试')
    return
  }
  recognizing.value = true
  personaStore.setSpeechState('listening')
}

onBeforeUnmount(() => {
  // 页面卸载时中止识别，避免把结果写回已销毁的组件
  recognizer.abort()
  if (recognizing.value) personaStore.setSpeechState('idle')
})

/** Enter 发送，Shift + Enter 换行；输入法组合中不拦截 */
function onKeydown(event: KeyboardEvent): void {
  if (event.key !== 'Enter' || event.shiftKey) return
  if (event.isComposing) return
  event.preventDefault()
  if (props.disabled || props.sending || !props.modelValue.trim()) return
  emit('send')
}
</script>

<style scoped>
.composer {
  display: flex;
  flex-direction: column;
  gap: 10px;
  flex: none;
  padding: 14px 18px 16px;
  border: 0;
  border-radius: 0;
  background: #ffffff;
  box-shadow: none;
}

.composer__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.composer__kb {
  width: 200px;
}

.composer__hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.composer :deep(.el-textarea__inner) {
  padding: 10px 12px;
  border-radius: var(--app-radius-md);
  background: #ffffff;
  box-shadow: 0 0 0 1px var(--el-input-border-color) inset;
}

.composer :deep(.el-textarea__inner:hover) {
  box-shadow: 0 0 0 1px var(--el-input-hover-border-color) inset;
}

.composer :deep(.el-textarea__inner:focus),
.composer :deep(.el-textarea__inner.is-focus) {
  box-shadow: 0 0 0 1px var(--el-input-focus-border-color) inset !important;
}

.composer__actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

.composer__mic--active {
  animation: pulse 1.2s infinite;
}

.composer__listening {
  font-size: 12px;
  color: var(--el-color-danger);
}

@keyframes pulse {
  50% {
    box-shadow: 0 0 0 4px var(--el-color-danger-light-8);
  }
}

@media (prefers-reduced-motion: reduce) {
  .composer__mic--active {
    animation: none;
  }
}

.composer__actions :deep(.el-button) {
  min-width: 82px;
}

@media (max-width: 600px) {
  .composer {
    padding: 12px;
  }

  .composer__toolbar {
    align-items: flex-start;
    flex-direction: column;
  }

  .composer__kb {
    width: 100%;
  }
}
</style>
