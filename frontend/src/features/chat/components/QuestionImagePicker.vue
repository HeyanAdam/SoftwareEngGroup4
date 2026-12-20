<template>
  <div class="question-picker">
    <div class="question-picker__head">
      <span class="question-picker__title">题目图片</span>
      <el-tag v-if="state.stage !== 'IDLE'" size="small" type="info" effect="plain">
        {{ stageText(state.stage) }}
      </el-tag>
      <el-button v-if="state.stage !== 'IDLE'" link size="small" @click="reset">取消</el-button>
    </div>

    <!-- 对话框只会在输入框完成选图后打开；这里短暂显示读取态。 -->
    <div v-if="state.stage === 'IDLE'" class="question-picker__loading">
      正在读取图片…
    </div>

    <!-- 已选择：预览 + 旋转 + 裁剪 -->
    <div v-else class="question-picker__body">
      <div class="question-picker__preview">
        <img :src="state.previewUrl ?? ''" alt="题目图片预览" />
        <div v-if="isBusy(state)" class="question-picker__mask">
          <el-progress type="circle" :percentage="state.progress" :width="72" />
          <span>{{ stageText(state.stage) }}</span>
        </div>
      </div>

      <div class="question-picker__panel">
        <template v-if="state.stage === 'READY_TO_SEND'">
          <p class="question-picker__hint">图片已识别完成。要针对这道题补充你的问题吗？</p>
          <el-input
            v-if="asking"
            v-model="askedText"
            type="textarea"
            :autosize="{ minRows: 2, maxRows: 4 }"
            maxlength="2000"
            show-word-limit
            data-test="asked-question"
            placeholder="针对这道题你还想问什么？"
          />
        </template>

        <el-alert
          v-if="state.stage === 'ERROR'"
          type="error"
          :closable="false"
          show-icon
          :title="state.errorMessage ?? '识别失败'"
        />

        <div class="question-picker__actions">
          <template v-if="state.stage === 'SELECTED'">
            <el-button @click="handleRotate">旋转</el-button>
            <el-button @click="zoom = Math.min(3, zoom + 0.25)">裁剪+</el-button>
            <el-button @click="zoom = Math.max(1, zoom - 0.25)">裁剪-</el-button>
            <el-button type="primary" :loading="loading" @click="handleRecognize">开始识别</el-button>
          </template>

          <template v-else-if="state.stage === 'ERROR'">
            <el-button v-if="state.retryable && state.taskId" @click="handleRetry">重试识别</el-button>
            <el-button type="primary" @click="reset">更换图片</el-button>
          </template>

          <template v-else-if="state.stage === 'READY_TO_SEND'">
            <template v-if="!asking">
              <el-button data-test="ask-image-question" @click="asking = true">我要提问</el-button>
              <el-button type="success" data-test="send-image-question" @click="handleSend">
                不提问，直接讲解
              </el-button>
            </template>
            <template v-else>
              <el-button type="success" data-test="send-image-question" @click="handleSend">
                发送
              </el-button>
              <el-button @click="asking = false">返回</el-button>
            </template>
          </template>

          <template v-else-if="state.stage === 'RECOGNIZING' && state.taskId">
            <el-button @click="handleCancel">取消识别</el-button>
          </template>

          <el-button v-if="!isBusy(state)" link @click="reset">删除这张</el-button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import {
  cancelImageQuestionTask,
  createImageQuestionTask,
  fetchImageQuestionTask,
  retryImageQuestionTask,
  uploadQuestionImage,
  type ImageQuestionTaskView,
} from '../imageQuestion.api'
import {
  compressImage,
  cropImage,
  initialPickerState,
  isBusy,
  pickerReducer,
  pollImageTask,
  rotateImage,
  stageText,
  type PickerEvent,
  type PickerState,
} from '../imageQuestion.task'

interface Props {
  /** 正在流式回答时不允许并发发送新图片题 */
  disabled?: boolean
}

const props = withDefaults(defineProps<Props>(), { disabled: false })

const emit = defineEmits<{
  /** 用户确认并点击发送：题干与任务 ID 交给页面走聊天入口 */
  send: [
    payload: {
      imageTaskId: number
      fileId: number | null
      question: string
      askedQuestion: string
      previewUrl: string | null
    },
  ]
  close: []
}>()

const state = ref<PickerState>(initialPickerState())
const original = ref<Blob | null>(null)
const rotated = ref<Blob | null>(null)
const zoom = ref(1)
const askedText = ref('')
/** 学生选了「我要提问」才展开提问输入框 */
const asking = ref(false)
const loading = ref(false)
let disposed = false

function dispatch(event: PickerEvent): void {
  state.value = pickerReducer(state.value, event)
}

/** 粘贴图片：截图工具直接 Ctrl+V 是很常见的入口 */
function onPaste(event: ClipboardEvent): void {
  const item = Array.from(event.clipboardData?.items ?? []).find((entry) =>
    entry.type.startsWith('image/'),
  )
  const file = item?.getAsFile()
  if (file) {
    event.preventDefault()
    void acceptFile(file)
  }
}

async function acceptFile(file: File): Promise<void> {
  if (props.disabled) return
  if (!['image/jpeg', 'image/png'].includes(file.type)) {
    dispatch({ type: 'failed', message: '只支持 JPG / PNG 图片', retryable: false })
    return
  }
  if (file.size > 10 * 1024 * 1024) {
    dispatch({ type: 'failed', message: '图片最大 10MB，请压缩后再上传', retryable: false })
    return
  }
  try {
    const compressed = await compressImage(file)
    original.value = compressed.blob
    rotated.value = null
    zoom.value = 1
    askedText.value = ''
    asking.value = false
    dispatch({ type: 'select', previewUrl: URL.createObjectURL(compressed.blob) })
  } catch (error) {
    dispatch({
      type: 'failed',
      message: error instanceof Error ? error.message : '图片处理失败',
      retryable: false,
    })
  }
}

/** 旋转与裁剪都在本地重新编码，避免把原始大图传上去 */
async function handleRotate(): Promise<void> {
  const source = rotated.value ?? original.value
  if (!source) return
  try {
    const result = await rotateImage(source, 90)
    rotated.value = result.blob
    dispatch({ type: 'select', previewUrl: URL.createObjectURL(result.blob) })
  } catch (error) {
    dispatch({ type: 'failed', message: error instanceof Error ? error.message : '旋转失败' })
  }
}

async function currentBlob(): Promise<Blob | null> {
  const source = rotated.value ?? original.value
  if (!source) return null
  if (zoom.value <= 1) return source
  const cropped = await cropImage(source, zoom.value)
  return cropped.blob
}

async function handleRecognize(): Promise<void> {
  if (loading.value) return
  const blob = await currentBlob()
  if (!blob) return
  loading.value = true
  dispatch({ type: 'uploadStart' })
  try {
    const uploaded = await uploadQuestionImage(blob, `question-${Date.now()}.jpg`, (percent) =>
      dispatch({ type: 'uploadProgress', percent }),
    )
    // 裁剪后的图与 local preview 保持一致
    dispatch({ type: 'uploaded', fileId: uploaded.fileId, previewUrl: state.value.previewUrl ?? uploaded.previewUrl })
    const created = await createImageQuestionTask(uploaded.fileId)
    dispatch({ type: 'recognizing', taskId: created.taskId })
    const view = await pollImageTask(created.taskId, {
      fetchTask: fetchImageQuestionTask,
      onUpdate: (item) => dispatch({ type: 'taskUpdated', view: item }),
    })
    if (view.status !== 'SUCCEEDED') {
      dispatch({ type: 'taskUpdated', view })
    }
  } catch (error) {
    dispatch({
      type: 'failed',
      message: error instanceof Error ? error.message : '识别失败，请重试',
    })
  } finally {
    loading.value = false
  }
}

async function handleRetry(): Promise<void> {
  const taskId = state.value.taskId
  if (!taskId) return
  loading.value = true
  try {
    await retryImageQuestionTask(taskId)
    dispatch({ type: 'recognizing', taskId })
    const view: ImageQuestionTaskView = await pollImageTask(taskId, {
      fetchTask: fetchImageQuestionTask,
      onUpdate: (item) => dispatch({ type: 'taskUpdated', view: item }),
    })
    if (view.status !== 'SUCCEEDED') dispatch({ type: 'taskUpdated', view })
  } catch (error) {
    dispatch({ type: 'failed', message: error instanceof Error ? error.message : '重试失败' })
  } finally {
    loading.value = false
  }
}

async function handleCancel(): Promise<void> {
  const taskId = state.value.taskId
  if (!taskId) return
  try {
    await cancelImageQuestionTask(taskId)
  } catch {
    // 取消失败不阻塞用户，任务会在下一次查询时回到终态
  }
  dispatch({ type: 'reset' })
}

function handleSend(): void {
  const taskId = state.value.taskId
  if (!taskId || props.disabled) return
  const question = state.value.recognition?.questionText?.trim() ?? ''
  if (!question) {
    dispatch({ type: 'failed', message: '未识别出题目内容，请更换图片后重试', retryable: false })
    return
  }
  emit('send', {
    imageTaskId: taskId,
    fileId: state.value.fileId,
    question,
    askedQuestion: askedText.value.trim(),
    previewUrl: state.value.previewUrl,
  })
  dispatch({ type: 'sent' })
  askedText.value = ''
  asking.value = false
}

function reset(): void {
  dispatch({ type: 'reset' })
  original.value = null
  rotated.value = null
  zoom.value = 1
  askedText.value = ''
  asking.value = false
  emit('close')
}

onMounted(() => {
  window.addEventListener('paste', onPaste)
})

onBeforeUnmount(() => {
  disposed = true
  window.removeEventListener('paste', onPaste)
  if (state.value.previewUrl?.startsWith('blob:')) {
    URL.revokeObjectURL(state.value.previewUrl)
  }
})

defineExpose({ state, acceptFile, handleRecognize, handleSend, reset, disposed })
</script>

<style scoped>
.question-picker {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: var(--app-radius-md);
  background: #fbfbfd;
}

.question-picker__head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.question-picker__title {
  font-weight: 600;
  font-size: 14px;
  color: var(--el-text-color-primary);
}

.question-picker__head :deep(.el-button) {
  margin-left: auto;
}

.question-picker__loading {
  display: flex;
  min-height: 180px;
  align-items: center;
  justify-content: center;
  flex-direction: column;
  gap: 8px;
  border: 1px dashed var(--el-border-color);
  border-radius: var(--app-radius-md);
  color: var(--el-text-color-secondary);
  background: #ffffff;
}

.question-picker__body {
  display: flex;
  gap: 12px;
  align-items: flex-start;
}

.question-picker__preview {
  position: relative;
  flex: 0 0 160px;
  width: 160px;
  height: 160px;
  overflow: hidden;
  border-radius: var(--app-radius-md);
  background: #ffffff;
  box-shadow: 0 0 0 1px var(--el-border-color-lighter) inset;
}

.question-picker__preview img {
  width: 100%;
  height: 100%;
  object-fit: contain;
}

.question-picker__mask {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  font-size: 12px;
  color: var(--el-text-color-regular);
  background: rgba(255, 255, 255, 0.86);
}

.question-picker__panel {
  display: flex;
  flex: 1;
  min-width: 0;
  flex-direction: column;
  gap: 8px;
}

.question-picker__hint {
  margin: 0;
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.question-picker__actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  align-items: center;
}

@media (max-width: 600px) {
  .question-picker__body {
    flex-direction: column;
  }

  .question-picker__preview {
    width: 100%;
    flex: none;
    height: 180px;
  }
}
</style>
