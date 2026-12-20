<template>
  <div class="persona-page">
    <AppPageHeader title="AI 伴学" :description="meta.description">
      <template #actions>
        <div class="persona-page__voice-settings">
          <el-switch
            :model-value="voiceEnabled"
            active-text="语音"
            :loading="persona.savingSettings"
            @update:model-value="handleToggleVoice"
          />
          <el-switch
            :model-value="autoReadEnabled"
            active-text="自动朗读"
            :loading="persona.savingSettings"
            :disabled="!voiceEnabled"
            @update:model-value="handleToggleAutoRead"
          />
        </div>
      </template>
    </AppPageHeader>

    <el-alert
      v-if="persona.errorMessage"
      class="persona-page__alert"
      :title="persona.errorMessage"
      type="error"
      show-icon
      :closable="false"
    />

    <div class="persona-page__body" v-loading="persona.loading && !persona.overview">
      <!-- 左栏：数字人 + 问候 + 快捷提问 -->
      <section class="persona-page__stage">
        <DigitalAvatar :mode="persona.mode" :state="persona.speechState" size="lg" />

        <PersonaBubble
          :greeting="greeting"
          :mode="persona.mode"
          :state="persona.speechState"
          :can-speak="ttsSupported"
          @read="handleReadGreeting"
        />

        <div class="persona-page__quick">
          <button
            v-for="prompt in QUICK_PROMPTS"
            :key="prompt"
            type="button"
            class="persona-page__quick-item"
            @click="handleQuickPrompt(prompt)"
          >
            {{ prompt }}
          </button>
        </div>
      </section>

      <!-- 右栏：模式 / 概览 / 打卡 -->
      <section class="persona-page__side">
        <PersonaModeSelector
          :current="persona.mode"
          :saving="persona.savingSettings"
          :disabled="!persona.overview"
          @select="handleSelectMode"
        />

        <PersonaOverviewCards
          v-if="persona.overview"
          :data="persona.overview"
          :loading="persona.loading"
          :error="overviewError"
          @retry="persona.loadOverview(true)"
        />

        <CheckinCard v-if="persona.overview" :data="persona.overview" @open="dialogVisible = true" />
      </section>
    </div>

    <CheckinDialog
      v-model="dialogVisible"
      :submitting="persona.checkingIn"
      :error="checkinError"
      :default-minutes="persona.overview?.estimatedStudyMinutes ?? 0"
      @submit="handleCheckin"
      @chat="handleLowMoodChat"
    />
  </div>
</template>

<script setup lang="ts">
// [精读] 所属任务：AI 数字人（/persona 页面外壳）。
// [精读] 文件定位：只做编排，不存业务状态：onMounted 调 persona.loadOverview() 拉唯一总数据，子组件全部读 Store；页面本身只管弹窗开关、提示语和跳聊天。
// [精读] 核心链路：handleSelectMode → persona.setMode（失败提示并保持原模式）；handleToggleVoice/AutoRead → saveSettings（voice 关闭时 stopCurrentSpeech）；handleReadGreeting 手动朗读问候语（startSpeech + 固定 token `persona:greeting`，与聊天/提醒共用同一状态机）；handleCheckin → persona.checkin（成功提示服务端 encouragement，失败保留弹窗与输入）。
// [精读] 易混：route.query.checkin==='1' 是桌宠「去打卡」带过来的，onMounted 和 watch 各处理一次（页面已挂载时再点也生效）；overviewError 仅在 overview 为空时透出，局部失败不挡形象和模式区。
// [精读] 边界：onBeforeUnmount 必须 stopCurrentSpeech()，否则离开页面后朗读器还在念；ttsSupported 只是隐藏朗读按钮的依据，真正兜底在 speech.ts。
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import DigitalAvatar from './components/DigitalAvatar.vue'
import PersonaBubble from './components/PersonaBubble.vue'
import PersonaModeSelector from './components/PersonaModeSelector.vue'
import PersonaOverviewCards from './components/PersonaOverviewCards.vue'
import CheckinCard from './components/CheckinCard.vue'
import CheckinDialog from './components/CheckinDialog.vue'
import { getModeMeta, LOW_MOOD_CHAT_PROMPT, QUICK_PROMPTS } from './lib/persona.copy'
import { isSpeechSynthesisSupported, startSpeech, stopCurrentSpeech } from './lib/speech'
import { usePersonaStore } from '../../app/stores/persona'
import type { CheckinPayload, PersonaMode } from './types'

const route = useRoute()
const router = useRouter()
const persona = usePersonaStore()

const dialogVisible = ref(false)
const checkinError = ref('')
const ttsSupported = isSpeechSynthesisSupported()
/** 问候语朗读的固定 token：不占聊天消息的 localId，但同样受全局单读约束 */
const GREETING_SPEECH_TOKEN = 'persona:greeting'

const meta = computed(() => getModeMeta(persona.mode))
const greeting = computed(() => persona.greeting)
const voiceEnabled = computed(() => persona.settings?.voiceEnabled ?? true)
const autoReadEnabled = computed(() => persona.settings?.autoRead ?? true)
/** 概览整体失败时才显示错误卡，数字人和模式区继续可用 */
const overviewError = computed(() =>
  persona.overview ? '' : persona.errorMessage,
)

// [精读] 进入页面：先拉 overview（Store 内 loaded/loading 会防重复），再看 query 决定是否直接开打卡弹窗。
onMounted(() => {
  void persona.loadOverview()
  // 桌宠「去打卡」带 query 进来，直接开弹窗
  if (route.query.checkin === '1') dialogVisible.value = true
})

watch(
  () => route.query.checkin,
  (value) => {
    if (value === '1') dialogVisible.value = true
  },
)

onBeforeUnmount(() => {
  stopCurrentSpeech()
})

async function handleSelectMode(next: PersonaMode): Promise<void> {
  const ok = await persona.setMode(next)
  if (!ok) {
    ElMessage.error(persona.errorMessage || '模式切换失败，已恢复原模式')
    return
  }
  ElMessage.success(`已切换到${getModeMeta(next).name}`)
}

async function handleToggleVoice(value: boolean | string | number): Promise<void> {
  const enabled = Boolean(value)
  try {
    await persona.saveSettings({ voiceEnabled: enabled })
    if (!enabled) stopCurrentSpeech()
  } catch {
    ElMessage.error(persona.errorMessage || '语音设置保存失败')
  }
}

async function handleToggleAutoRead(value: boolean | string | number): Promise<void> {
  const enabled = Boolean(value)
  try {
    await persona.saveSettings({ autoRead: enabled })
  } catch {
    ElMessage.error(persona.errorMessage || '自动朗读设置保存失败')
  }
}

// [精读] 手动朗读问候语：走 speech.ts 唯一入口 startSpeech（固定 token，不判五条件、不入 attempted 去重），会先停掉正在朗读的聊天/提醒，rate 由 startSpeech 读设置。
function handleReadGreeting(): void {
  const text = greeting.value || meta.value.fallbackGreeting
  startSpeech(GREETING_SPEECH_TOKEN, text, {
    onError: (message) => ElMessage.warning(message),
  })
}

// [精读] 提交打卡：成功即关弹窗并弹服务端返回的鼓励语（不是前端拼的）；失败只写 checkinError，弹窗保持打开供用户修改重试。
async function handleCheckin(payload: CheckinPayload): Promise<void> {
  checkinError.value = ''
  try {
    const result = await persona.checkin(payload)
    dialogVisible.value = false
    ElMessage.success(result?.encouragement || '打卡成功')
  } catch (error) {
    // 弹窗不关、输入不清空，用户改完可以直接重试
    checkinError.value = error instanceof Error ? error.message : '打卡失败，请重试'
  }
}

function handleQuickPrompt(prompt: string): void {
  persona.openChatWithPrompt(prompt)
  void router.push('/chat')
}

function handleLowMoodChat(): void {
  persona.openChatWithPrompt(LOW_MOOD_CHAT_PROMPT)
  dialogVisible.value = false
  void router.push('/chat')
}
</script>

<style scoped>
.persona-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.persona-page__alert {
  margin-bottom: 4px;
}

.persona-page__voice-settings {
  display: flex;
  align-items: center;
  gap: 14px;
}

.persona-page__body {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.persona-page__stage {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
  padding: 20px 16px;
  border-radius: 12px;
  background: var(--el-fill-color-lighter);
}

.persona-page__quick {
  display: grid;
  gap: 8px;
  width: 100%;
}

.persona-page__quick-item {
  padding: 8px 12px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  background: #fff;
  font-size: 13px;
  text-align: left;
  cursor: pointer;
}

.persona-page__quick-item:hover {
  border-color: var(--el-color-primary-light-5);
  color: var(--el-color-primary);
}

.persona-page__side {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.persona-page__side > * {
  padding: 16px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  background: #fff;
}

@media (max-width: 768px) {
  .persona-page__body {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
