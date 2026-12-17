<template>
  <div class="answer-recorder">
    <el-alert
      v-if="unsupportedReason"
      type="warning"
      :closable="false"
      show-icon
      :title="unsupportedTitle"
    />

    <el-alert
      v-if="permissionError"
      type="error"
      :closable="true"
      show-icon
      :title="permissionError"
      class="answer-recorder__alert"
      @close="permissionError = ''"
    />

    <!-- 未开始：入口按钮 -->
    <div v-if="phase === 'idle' && supported" class="answer-recorder__entry">
      <p class="answer-recorder__hint">
        点击开始后将请求摄像头与麦克风权限，准备 {{ prepareSeconds }} 秒后自动开始录制，
        录制上限 {{ answerSeconds }} 秒（到点自动停止，也可手动提前停止）。
      </p>
      <el-button
        type="primary"
        size="large"
        :loading="requesting"
        :disabled="disabled"
        data-test="start-record"
        @click="begin"
      >
        开始录制
      </el-button>
    </div>

    <!-- 准备 / 录制中：实时画面 + 倒计时 -->
    <div v-else-if="phase === 'preparing' || phase === 'recording'" class="answer-recorder__stage">
      <div class="answer-recorder__video-wrap">
        <video ref="videoRef" class="answer-recorder__video" muted autoplay playsinline />
        <div v-if="phase === 'preparing'" class="answer-recorder__mask">
          <span class="answer-recorder__countdown">{{ recorder.remainingSeconds.value }}</span>
          <span>秒后开始录制，请调整状态</span>
        </div>
        <div v-else class="answer-recorder__badge">
          <span class="answer-recorder__dot" />
          录制中 · 剩余 {{ recorder.remainingSeconds.value }} 秒
        </div>
      </div>
      <div class="answer-recorder__actions">
        <el-button v-if="phase === 'recording'" type="primary" data-test="stop-record" @click="stopManually">
          停止录制
        </el-button>
        <el-button data-test="cancel-record" @click="cancelRecording">取消</el-button>
      </div>
    </div>

    <!-- 录制完成：回看 + 重录 / 提交 -->
    <div v-else-if="phase === 'recorded' && recorded" class="answer-recorder__stage">
      <div class="answer-recorder__video-wrap">
        <video ref="videoRef" class="answer-recorder__video" controls playsinline :src="recorded.previewUrl" />
      </div>
      <p class="answer-recorder__meta">本次作答时长 {{ recorded.durationSeconds }} 秒，请回看确认后提交分析。</p>
      <el-progress
        v-if="submitting"
        class="answer-recorder__progress"
        :percentage="uploadPercent"
        :stroke-width="8"
      />
      <div class="answer-recorder__actions">
        <el-button data-test="retake-record" :disabled="submitting" @click="retake">重新录制</el-button>
        <el-button
          type="primary"
          :loading="submitting"
          :disabled="disabled"
          data-test="submit-record"
          @click="submitRecording"
        >
          提交分析
        </el-button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onUnmounted, ref, watch } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { InterviewRecorder, RecorderError } from '../lib/recorder'

const props = withDefaults(
  defineProps<{
    /** 准备倒计时秒数（题目 prepareSeconds） */
    prepareSeconds: number
    /** 回答时长上限秒数（题目 answerSeconds） */
    answerSeconds: number
    /** 父页面提交中：禁用重录 / 提交按钮并展示进度 */
    submitting?: boolean
    /** 上传进度 0-100 */
    uploadPercent?: number
    /** 无 interview:create 权限等场景整体禁用 */
    disabled?: boolean
  }>(),
  { submitting: false, uploadPercent: 0, disabled: false },
)

const emit = defineEmits<{
  /** 录制产物交给父页面走「上传 → media → analyze」提交链 */
  submit: [payload: { blob: Blob; durationSeconds: number }]
}>()

const recorder = new InterviewRecorder()
const unsupportedReason = recorder.unsupportedReason()
const supported = unsupportedReason === null
const unsupportedTitle = computed(() =>
  unsupportedReason === 'insecure-context'
    ? '当前访问地址不是安全上下文（局域网 HTTP），浏览器禁止调用摄像头与麦克风。请改用 HTTPS 地址访问，或在本机用 http://localhost 打开后再录制。'
    : '当前浏览器不支持摄像头录制，请更换最新版 Chrome 或 Edge 浏览器后重试。',
)
const phase = recorder.phase
const recorded = computed(() => recorder.result)

const videoRef = ref<HTMLVideoElement | null>(null)
const requesting = ref(false)
const permissionError = ref('')

/** 请求媒体权限 → 启动倒计时流程（实时画面在 phase 进入 preparing/recording 后挂载） */
async function begin(): Promise<void> {
  permissionError.value = ''
  requesting.value = true
  try {
    await recorder.requestMedia()
    recorder.start(props.prepareSeconds, props.answerSeconds)
  } catch (error) {
    // 权限拒绝 / 设备缺失：给出明确的中文提示与指引，不进入录制态
    permissionError.value =
      error instanceof RecorderError ? error.message : '启动摄像头失败，请重试'
  } finally {
    requesting.value = false
  }
}

function attachLive(stream: MediaStream): void {
  const video = videoRef.value
  if (!video) return
  video.srcObject = stream
  void video.play().catch(() => {
    // 自动播放被拦截时静默：画面仍会在用户交互后恢复
  })
}

function detachVideo(): void {
  const video = videoRef.value
  if (!video) return
  video.pause()
  video.srcObject = null
  video.removeAttribute('src')
}

/** 手动提前停止（与倒计时到点自动停止走同一出口） */
function stopManually(): void {
  void recorder.stop().catch(() => {
    permissionError.value = '停止录制失败，请重新录制'
    recorder.cancel()
  })
}

function cancelRecording(): void {
  detachVideo()
  recorder.cancel()
}

/** 重新录制：丢弃当前产物（cleanup 语义的 cancel），重新走权限 + 倒计时流程 */
function retake(): void {
  detachVideo()
  recorder.cancel()
  void begin()
}

function submitRecording(): void {
  const result = recorder.result
  if (!result || props.submitting) return
  emit('submit', { blob: result.blob, durationSeconds: result.durationSeconds })
}

// video 元素随 phase 切换重新渲染：进入准备/录制后挂实时流，进入回看后解绑实时流
watch(phase, async (next) => {
  if (next === 'preparing' || next === 'recording') {
    await nextTick()
    const stream = recorder.getStream()
    if (stream) attachLive(stream)
  } else if (next === 'recorded') {
    await nextTick()
    const video = videoRef.value
    if (video) video.srcObject = null
  }
})

/**
 * cleanup 覆盖契约要求的全部场景：
 * 路由离开（onBeforeRouteLeave）、组件卸载（onUnmounted）在这里兜底；
 * 提交成功 / 上传失败退出由父页面调用 expose 的 cleanup（内部同样是幂等的 recorder.cleanup）。
 */
function cleanupAll(): void {
  detachVideo()
  recorder.cleanup()
}

onBeforeRouteLeave(() => {
  cleanupAll()
  return true
})

onBeforeUnmount(cleanupAll)
onUnmounted(cleanupAll)

defineExpose({ cleanup: cleanupAll, recorder })
</script>

<style scoped>
.answer-recorder {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.answer-recorder__entry {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--app-space-4);
  padding: var(--app-space-8) var(--app-space-4);
  border: var(--app-border-width) dashed var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: var(--app-color-surface-soft);
}

.answer-recorder__hint {
  margin: 0;
  max-width: 480px;
  text-align: center;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-muted);
}

.answer-recorder__stage {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.answer-recorder__video-wrap {
  position: relative;
  width: 100%;
  max-width: 640px;
  margin: 0 auto;
  border-radius: var(--app-radius-lg);
  overflow: hidden;
  background: #101512;
}

.answer-recorder__video {
  display: block;
  width: 100%;
  aspect-ratio: 16 / 9;
  background: #101512;
}

.answer-recorder__mask {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--app-space-2);
  font-size: var(--app-font-size-sm);
  color: #f2f7f3;
  background: rgb(16 21 18 / 55%);
}

.answer-recorder__countdown {
  font-size: var(--app-font-size-xl);
  font-weight: 700;
}

.answer-recorder__badge {
  position: absolute;
  top: var(--app-space-3);
  left: var(--app-space-3);
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
  padding: var(--app-space-1) var(--app-space-3);
  border-radius: var(--app-radius-pill);
  font-size: var(--app-font-size-xs);
  color: #ffffff;
  background: rgb(16 21 18 / 65%);
}

.answer-recorder__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--app-color-danger);
  animation: recorder-blink 1s infinite;
}

@keyframes recorder-blink {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.25;
  }
}

.answer-recorder__meta {
  margin: 0;
  text-align: center;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);
}

.answer-recorder__progress {
  max-width: 640px;
  margin: 0 auto;
  width: 100%;
}

.answer-recorder__actions {
  display: flex;
  justify-content: center;
  gap: var(--app-space-3);
}
</style>
