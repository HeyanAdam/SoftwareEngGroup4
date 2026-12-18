<template>
  <div class="question-picker">
    <div class="question-picker__head">
      <span class="question-picker__title">拍照搜题</span>
      <el-tag v-if="state.stage !== 'IDLE'" size="small" type="info" effect="plain">
        {{ stageText(state.stage) }}
      </el-tag>
      <el-button v-if="state.stage !== 'IDLE'" link size="small" @click="reset">重新选择</el-button>
    </div>

    <!-- 未选择：三种入口（相册 / 拍照 / 拖拽粘贴），移动端 capture 直接调起后置摄像头 -->
    <div
      v-if="state.stage === 'IDLE'"
      class="question-picker__drop"
      data-test="picker-drop"
      @dragover.prevent
      @drop.prevent="onDrop"
    >
      <el-icon class="question-picker__icon"><Camera /></el-icon>
      <p class="question-picker__hint">拖入图片、Ctrl+V 粘贴，或从下面选一种方式</p>
      <div class="question-picker__entry">
        <el-button type="primary" plain @click="openAlbum">相册选择</el-button>
        <el-button plain @click="openCamera">手机拍照</el-button>
        <span class="question-picker__limit">仅支持 JPG / PNG，最大 10MB</span>
      </div>
      <input
        ref="albumInput"
        type="file"
        accept="image/jpeg,image/png"
        class="question-picker__native"
        data-test="album-input"
        @change="onFileChange"
      />
      <input
        ref="cameraInput"
        type="file"
        accept="image/jpeg,image/png"
        capture="environment"
        class="question-picker__native"
        data-test="camera-input"
        @change="onFileChange"
      />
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
        <div v-if="state.stage === 'CONFIRMING' || state.stage === 'READY_TO_SEND'" class="question-picker__meta">
          <div class="question-picker__row">
            <span class="label">科目</span>
            <el-tag size="small" effect="plain">{{ subjectText }}</el-tag>
            <span class="label">识别把握</span>
            <el-tag size="small" :type="lowConfidence ? 'warning' : 'success'" effect="plain">
              {{ confidenceText }}
            </el-tag>
          </div>
          <div v-if="knowledgePoints.length" class="question-picker__row">
            <span class="label">知识点</span>
            <el-tag
              v-for="point in knowledgePoints"
              :key="point"
              size="small"
              type="info"
              effect="plain"
            >
              {{ point }}
            </el-tag>
          </div>
          <el-alert
            v-if="lowConfidence"
            type="warning"
            :closable="false"
            show-icon
            title="识别结果可能不准确，请确认题干和公式后再发送。"
          />
          <el-input
            v-model="editedText"
            type="textarea"
            :autosize="{ minRows: 3, maxRows: 8 }"
            maxlength="2000"
            show-word-limit
            data-test="recognized-text"
            placeholder="可修改识别出的题干，再发送给 AI"
          />
        </div>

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

          <template v-else-if="state.stage === 'CONFIRMING'">
            <el-button type="primary" data-test="confirm-recognition" @click="handleConfirm">
              确认识别结果
            </el-button>
          </template>

          <template v-else-if="state.stage === 'READY_TO_SEND'">
            <el-button type="success" data-test="send-image-question" @click="handleSend">
              发送给 AI 讲解
            </el-button>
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
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Camera } from '@element-plus/icons-vue'
import {
  cancelImageQuestionTask,
  createImageQuestionTask,
  fetchImageQuestionTask,
  retryImageQuestionTask,
  uploadQuestionImage,
  type ImageQuestionTaskView,
} from '../imageQuestion.api'
import {
  buildQuestionText,
  compressImage,
  cropImage,
  initialPickerState,
  isBusy,
  pickerReducer,
  pollImageTask,
  rotateImage,
  shouldWarnLowConfidence,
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
    payload: { imageTaskId: number; fileId: number | null; question: string; previewUrl: string | null },
  ]
  close: []
}>()

const albumInput = ref<HTMLInputElement | null>(null)
const cameraInput = ref<HTMLInputElement | null>(null)
const state = ref<PickerState>(initialPickerState())
const original = ref<Blob | null>(null)
const rotated = ref<Blob | null>(null)
const zoom = ref(1)
const editedText = ref('')
const loading = ref(false)
let disposed = false

const lowConfidence = computed(() => shouldWarnLowConfidence(state.value.recognition?.confidence))
const knowledgePoints = computed(() => state.value.recognition?.knowledgePoints ?? [])
const subjectText = computed(() => {
  const subject = state.value.recognition?.subject
  if (!subject) return '未识别'
  // 后端现在只返回 408 四门课的中文名；历史任务可能留着旧代码，统一标注而不是显示其他科目
  const legacy: Record<string, string> = { MATH: '非 408 历史结果', ENGLISH: '非 408 历史结果', POLITICS: '非 408 历史结果' }
  return legacy[subject] ?? subject
})
const confidenceText = computed(() => {
  const value = state.value.recognition?.confidence
  return value === undefined || value === null ? '未知' : `${Math.round(value * 100)}%`
})

function dispatch(event: PickerEvent): void {
  state.value = pickerReducer(state.value, event)
}

watch(
  () => state.value.recognition,
  (recognition) => {
    if (recognition) editedText.value = recognition.questionText
  },
)

function openAlbum(): void {
  albumInput.value?.click()
}

function openCamera(): void {
  cameraInput.value?.click()
}

function onFileChange(event: Event): void {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (file) void acceptFile(file)
}

function onDrop(event: DragEvent): void {
  const file = event.dataTransfer?.files?.[0]
  if (file) void acceptFile(file)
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

function handleConfirm(): void {
  dispatch({ type: 'confirm' })
}

function handleSend(): void {
  const taskId = state.value.taskId
  if (!taskId || props.disabled) return
  const question = buildQuestionText(state.value.recognition, editedText.value)
  emit('send', {
    imageTaskId: taskId,
    fileId: state.value.fileId,
    question,
    previewUrl: state.value.previewUrl,
  })
  dispatch({ type: 'sent' })
}

function reset(): void {
  dispatch({ type: 'reset' })
  original.value = null
  rotated.value = null
  zoom.value = 1
  editedText.value = ''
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

defineExpose({ state, acceptFile, handleRecognize, handleConfirm, handleSend, reset, disposed })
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

.question-picker__drop {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 18px 12px;
  border: 1px dashed var(--el-border-color);
  border-radius: var(--app-radius-md);
  background: #ffffff;
}

.question-picker__icon {
  font-size: 26px;
  color: var(--el-text-color-secondary);
}

.question-picker__hint {
  margin: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.question-picker__entry {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  justify-content: center;
}

.question-picker__limit {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}

.question-picker__native {
  display: none;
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

.question-picker__meta {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.question-picker__row {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.question-picker__row .label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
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
