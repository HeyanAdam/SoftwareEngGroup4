<template>
  <div class="composer">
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
      <el-tooltip content="选择本地题目截图（JPG/PNG，10MB 以内）" placement="top">
        <el-button
          class="composer__camera"
          :disabled="disabled || sending"
          plain
          @click="openFileDialog"
        >
          <span class="composer__camera-icon">📎</span>上传题目图片
        </el-button>
      </el-tooltip>
      <el-tooltip content="上传题目文档（txt / md / docx / pdf），自动抽成题干文字" placement="top">
        <el-button
          class="composer__camera"
          :disabled="disabled || sending"
          plain
          :loading="docParsing"
          @click="openDocDialog"
        >
          <span class="composer__camera-icon">📄</span>{{ docParsing ? '解析中…' : '上传文档' }}
        </el-button>
      </el-tooltip>
      <el-tooltip content="展开拍照/粘贴/拖拽面板" placement="top">
        <el-button
          class="composer__camera"
          :disabled="disabled || sending"
          text
          aria-label="拍照搜题"
          @click="emit('pick-image')"
        >
          <span class="composer__camera-icon">📷</span>拍照搜题
        </el-button>
      </el-tooltip>
      <!-- 真正的文件选择框：不显示，点按钮时由浏览器弹出系统选图窗口 -->
      <input
        ref="fileInput"
        type="file"
        accept="image/jpeg,image/png"
        class="composer__file"
        data-test="composer-file"
        @change="onFileChange"
      />
      <!-- 文档选择框：txt / md / docx / pdf -->
      <input
        ref="docInput"
        type="file"
        accept=".txt,.md,.docx,.pdf"
        class="composer__file"
        data-test="composer-doc"
        @change="onDocChange"
      />
      <span class="composer__hint-inline">图片 JPG/PNG · 文档 txt/md/docx/pdf · 最大 10MB</span>
      <span class="composer__spacer" />
      <el-button v-if="!sending" type="primary" :disabled="disabled || !modelValue.trim()" @click="emit('send')">
        发送
      </el-button>
      <el-button v-else type="danger" plain @click="emit('stop')">停止生成</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'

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
  /** 点击「拍照搜题」，由父组件打开图片选择器 */
  'pick-image': []
  /** 选了本地文件：交给父组件直接喂给识别面板 */
  'select-file': [file: File]
  /** 选了题目文档：交给父组件解析成题干文字 */
  'select-doc': [file: File]
}>()

const fileInput = ref<HTMLInputElement | null>(null)
const docInput = ref<HTMLInputElement | null>(null)
/** 文档解析中：按钮显示「解析中…」，避免重复点击 */
const docParsing = ref(false)

function openFileDialog(): void {
  if (props.disabled || props.sending) return
  fileInput.value?.click()
}

function onFileChange(event: Event): void {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (file) emit('select-file', file)
}

function openDocDialog(): void {
  if (props.disabled || props.sending || docParsing.value) return
  docInput.value?.click()
}

function onDocChange(event: Event): void {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (file) emit('select-doc', file)
}

/** 父组件解析期间调用，控制按钮 loading */
function setDocParsing(value: boolean): void {
  docParsing.value = value
}

defineExpose({ setDocParsing })

function onInput(value: string): void {
  emit('update:modelValue', value)
}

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

.composer__spacer {
  flex: 1;
}

.composer__file {
  display: none;
}

.composer__hint-inline {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}

.composer__camera {
  color: #5b6b84;
  font-weight: 500;
}

.composer__camera:hover {
  color: #3f5170;
  background: #eef2f7;
}

.composer__camera-icon {
  margin-right: 4px;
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
