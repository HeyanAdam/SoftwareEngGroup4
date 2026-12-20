<template>
  <div class="interview-session">
    <AppPageHeader :title="pageTitle" :description="pageDescription">
      <template #actions>
        <AppStatusTag v-if="session" :type="statusTagType" :label="statusText" />
        <el-button size="small" @click="goHome">返回首页</el-button>
      </template>
    </AppPageHeader>

    <AppAsyncState :loading="loading && !session" :loading-rows="6" :error="loadError" @retry="loadSession">
      <template v-if="session">
        <!-- 题目卡片：所有状态都展示 -->
        <AppSectionCard title="复试题目">
          <template #actions>
            <el-button
              v-if="speechSupported"
              size="small"
              :type="speaking ? 'warning' : 'default'"
              plain
              data-test="speak-question"
              @click="toggleSpeak"
            >
              {{ speaking ? '停止朗读' : '朗读题目' }}
            </el-button>
          </template>
          <p class="interview-session__question">{{ session.question.content }}</p>
          <div class="interview-session__meta">
            <el-tag size="small" effect="plain" type="info">{{ session.question.category }}</el-tag>
            <span>准备 {{ session.question.prepareSeconds }} 秒</span>
            <span>作答 {{ session.question.answerSeconds }} 秒</span>
          </div>
        </AppSectionCard>

        <!-- CREATED：录制 → 预览 → 提交分析 -->
        <AppSectionCard v-if="session.status === 'CREATED'" title="录制作答">
          <el-alert
            v-if="submitError"
            type="error"
            :closable="true"
            show-icon
            :title="submitError"
            class="interview-session__alert"
            @close="submitError = ''"
          />
          <AnswerRecorder
            v-if="canCreate"
            ref="recorderRef"
            :prepare-seconds="session.question.prepareSeconds"
            :answer-seconds="session.question.answerSeconds"
            :submitting="submitting"
            :upload-percent="uploadPercent"
            @submit="handleSubmitRecording"
          />
          <el-alert
            v-else
            type="info"
            :closable="false"
            show-icon
            title="你没有创建复试训练的权限（interview:create），仅可查看会话内容。"
          />
        </AppSectionCard>

        <!-- UPLOADED：已上传未触发分析（analyze 中断的兜底入口） -->
        <AppSectionCard v-else-if="session.status === 'UPLOADED'" title="提交分析">
          <p class="interview-session__hint">作答视频已上传，点击下方按钮开始 AI 分析。</p>
          <el-button
            v-if="canCreate"
            type="primary"
            :loading="submitting"
            @click="handleAnalyze"
          >
            提交分析
          </el-button>
        </AppSectionCard>

        <!-- ANALYZING：轮询等待 -->
        <AppSectionCard v-else-if="session.status === 'ANALYZING'" title="AI 分析中">
          <div class="interview-session__analyzing">
            <el-progress type="circle" :percentage="analyzingPercent" :width="88" :indeterminate="!pollTimedOut" />
            <p class="interview-session__hint">
              正在对作答进行转写与四维评估，通常需要 1~3 分钟，请勿关闭页面。
            </p>
            <el-alert
              v-if="pollTimedOut"
              type="warning"
              :closable="false"
              show-icon
              title="仍在分析，稍后在历史列表查看结果"
              description="分析时间超出预期，已停止自动刷新。你可以返回首页，在历史会话中稍后再进来查看报告。"
            />
          </div>
        </AppSectionCard>

        <!-- FINISHED：分析报告（深链 /practice/interview/{sessionId} 直达这里） -->
        <InterviewReportView v-else-if="session.status === 'FINISHED' && session.report" :report="session.report" />

        <AppSectionCard v-else-if="session.status === 'FINISHED'" title="分析报告">
          <el-alert type="warning" :closable="false" show-icon title="会话已完成，但报告数据缺失，请稍后刷新重试。" />
        </AppSectionCard>

        <!-- FAILED：失败原因 + 原会话重试（后端允许 FAILED→ANALYZING）或回首页重录 -->
        <AppSectionCard v-else-if="session.status === 'FAILED'" title="分析失败">
          <el-alert
            type="error"
            :closable="false"
            show-icon
            :title="session.failReason || '本次分析失败'"
            description="可先重试分析（如转写服务临时不可用）；若音频本身有问题，请返回首页重新选题并录制。"
          />
          <div class="interview-session__failed-actions">
            <el-button v-if="canCreate" type="primary" :loading="submitting" @click="handleAnalyze">
              重试分析
            </el-button>
            <el-button :type="canCreate ? 'default' : 'primary'" @click="goHome">返回首页重新选题</el-button>
            <el-button @click="loadSession">刷新状态</el-button>
          </div>
        </AppSectionCard>
      </template>
    </AppAsyncState>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, onUnmounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import AppStatusTag from '../../shared/components/AppStatusTag.vue'
import { ApiError, createIdempotencyKey } from '../../shared/api/request'
import { PERMISSIONS } from '../../shared/constants/permissions'
import { usePermission } from '../../shared/utils/permission'
import {
  isSpeechSynthesisSupported,
  startSpeech,
  stopSpeechIfToken,
} from '../persona/lib/speech'
import { FileApiError } from '../file/file.error'
import {
  analyzeInterviewSession,
  fetchInterviewSession,
  uploadInterviewMedia,
} from './api'
import AnswerRecorder from './components/AnswerRecorder.vue'
import InterviewReportView from './components/InterviewReportView.vue'
import { uploadRecording } from './lib/upload'
import { INTERVIEW_HOME_PATH } from './paths'
import {
  INTERVIEW_STATUS_TAG,
  INTERVIEW_STATUS_TEXT,
  type InterviewSessionDetail,
} from './types'

/** 轮询契约：3 秒一次，最多 100 次（5 分钟），超时停止并提示稍后查看 */
const POLL_INTERVAL_MS = 3000
const POLL_MAX_ATTEMPTS = 100

const route = useRoute()
const router = useRouter()
const { hasPermission } = usePermission()

const canCreate = computed(() => hasPermission(PERMISSIONS.INTERVIEW_CREATE))

/** 路由参数 → 会话 id；深链 /practice/interview/{sessionId} 与首页跳转共用 */
const sessionId = computed(() => Number(route.params.sessionId))
const session = ref<InterviewSessionDetail | null>(null)
const loading = ref(false)
const loadError = ref('')

const recorderRef = ref<InstanceType<typeof AnswerRecorder> | null>(null)
const submitting = ref(false)
const submitError = ref('')
const uploadPercent = ref(0)
let analyzeIdempotencyKey = ''

const pollTimedOut = ref(false)
const analyzingPercent = ref(0)
let pollTimer: ReturnType<typeof setInterval> | null = null
let pollAttempts = 0

const statusText = computed(() =>
  session.value ? (INTERVIEW_STATUS_TEXT[session.value.status] ?? session.value.status) : '',
)
const statusTagType = computed(
  () =>
    (session.value
      ? INTERVIEW_STATUS_TAG[session.value.status]
      : undefined) ?? 'info',
)
const pageTitle = computed(() => '复试训练会话')
const pageDescription = computed(() =>
  session.value ? `会话 #${session.value.sessionId} · ${session.value.question.category}` : '',
)

function errorMessageOf(error: unknown, fallback: string): string {
  if (error instanceof ApiError || error instanceof FileApiError) return error.message
  if (error instanceof Error && error.message) return error.message
  return fallback
}

async function loadSession(): Promise<void> {
  if (!Number.isSafeInteger(sessionId.value) || sessionId.value <= 0) {
    loadError.value = '会话地址不合法，请从首页重新进入'
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    const detail = await fetchInterviewSession(sessionId.value)
    session.value = detail
    if (detail.status === 'ANALYZING') {
      startPolling()
    } else {
      stopPolling()
    }
  } catch (error) {
    loadError.value = errorMessageOf(error, '会话加载失败，请重试')
  } finally {
    loading.value = false
  }
}

// ============ 提交链：上传文件 → 绑定 media → 触发 analyze ============

async function handleSubmitRecording(payload: { blob: Blob; durationSeconds: number }): Promise<void> {
  if (submitting.value) return
  submitting.value = true
  submitError.value = ''
  uploadPercent.value = 0
  try {
    const uploaded = await uploadRecording(payload.blob, sessionId.value, (percent) => {
      uploadPercent.value = percent
    })
    // FileObject 的主键字段名是 id（不是 fileId），契约见 features/file/types.ts
    await uploadInterviewMedia(sessionId.value, uploaded.id, payload.durationSeconds)
    await analyzeInterviewSession(sessionId.value, analysisKey())
    analyzeIdempotencyKey = ''
    // 录制正常结束并完成提交：按契约调用 cleanup（幂等），释放预览地址
    recorderRef.value?.cleanup()
    await loadSession()
  } catch (error) {
    // 上传失败：保留录制产物便于重试提交；用户离开页面时路由守卫会 cleanup
    submitError.value = errorMessageOf(error, '提交失败，请重试')
  } finally {
    submitting.value = false
  }
}

async function handleAnalyze(): Promise<void> {
  if (submitting.value) return
  submitting.value = true
  submitError.value = ''
  try {
    await analyzeInterviewSession(sessionId.value, analysisKey())
    analyzeIdempotencyKey = ''
    await loadSession()
  } catch (error) {
    submitError.value = errorMessageOf(error, '提交分析失败，请重试')
    ElMessage.error(submitError.value)
  } finally {
    submitting.value = false
  }
}

function analysisKey(): string {
  if (!analyzeIdempotencyKey) analyzeIdempotencyKey = createIdempotencyKey()
  return analyzeIdempotencyKey
}

watch(sessionId, () => {
  analyzeIdempotencyKey = ''
})

// ============ ANALYZING 轮询 ============

function startPolling(): void {
  stopPolling()
  pollTimedOut.value = false
  pollAttempts = 0
  analyzingPercent.value = 0
  pollTimer = setInterval(() => {
    void pollOnce()
  }, POLL_INTERVAL_MS)
}

async function pollOnce(): Promise<void> {
  pollAttempts += 1
  analyzingPercent.value = Math.min(99, Math.round((pollAttempts / POLL_MAX_ATTEMPTS) * 100))
  if (pollAttempts > POLL_MAX_ATTEMPTS) {
    stopPolling()
    pollTimedOut.value = true
    analyzingPercent.value = 100
    return
  }
  try {
    const detail = await fetchInterviewSession(sessionId.value)
    session.value = detail
    if (detail.status !== 'ANALYZING') {
      stopPolling()
      analyzingPercent.value = 100
    }
  } catch {
    // 单次网络抖动不打断轮询，下一轮继续
  }
}

function stopPolling(): void {
  if (pollTimer !== null) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

// ============ 数字人念题（可选加分项，复用 persona/lib/speech） ============
// [精读] 所属任务：AI 数字人（外部接入点：复试念题）。
// [精读] 链路：走 speech.ts 唯一入口 startSpeech（固定 token `interview:question`），与聊天/提醒/问候共用同一状态机；本地 speaking 只控制按钮文案，TTS 失败静默不影响答题主流程。
// [精读] 边界：浏览器不支持时按钮不渲染（speechSupported）；离开路由/unmount 必须 stopSpeechIfToken(本 token)，只停自己念的题，不会误停其他朗读。

const INTERVIEW_SPEECH_TOKEN = 'interview:question'
const speechSupported = isSpeechSynthesisSupported()
const speaking = ref(false)

function stopQuestionSpeech(): void {
  stopSpeechIfToken(INTERVIEW_SPEECH_TOKEN)
  speaking.value = false
}

function toggleSpeak(): void {
  if (speaking.value) {
    stopQuestionSpeech()
    return
  }
  const content = session.value?.question.content ?? ''
  if (!content) return
  // 语速由 startSpeech 读 personaStore.settings.speechRate；TTS 失败静默，不影响主流程
  startSpeech(INTERVIEW_SPEECH_TOKEN, content, {
    onStart: () => {
      speaking.value = true
    },
    onEnd: () => {
      speaking.value = false
    },
    onError: () => {
      speaking.value = false
    },
  })
}

// ============ 导航与清理 ============

function goHome(): void {
  void router.push(INTERVIEW_HOME_PATH)
}

onMounted(() => {
  void loadSession()
})

// 路由离开 / 组件卸载：停止轮询与朗读（录制器清理在 AnswerRecorder 内部同样双保险）
onBeforeRouteLeave(() => {
  stopPolling()
  stopQuestionSpeech()
  recorderRef.value?.cleanup()
  return true
})

onBeforeUnmount(() => {
  stopPolling()
  stopQuestionSpeech()
})

onUnmounted(() => {
  stopPolling()
  stopQuestionSpeech()
  recorderRef.value?.cleanup()
})
</script>

<style scoped>
.interview-session {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.interview-session__question {
  margin: 0;
  font-size: var(--app-font-size-md);
  line-height: var(--app-line-height-base);
  color: var(--app-color-text);
  white-space: pre-wrap;
  word-break: break-word;
}

.interview-session__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-3);
  margin-top: var(--app-space-3);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.interview-session__alert {
  margin-bottom: var(--app-space-3);
}

.interview-session__hint {
  margin: 0 0 var(--app-space-3);
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);
}

.interview-session__analyzing {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--app-space-3);
  padding: var(--app-space-6) 0;
  text-align: center;
}

.interview-session__analyzing .el-alert {
  width: 100%;
  max-width: 520px;
  text-align: left;
}

.interview-session__failed-actions {
  display: flex;
  gap: var(--app-space-3);
  margin-top: var(--app-space-4);
}
</style>
