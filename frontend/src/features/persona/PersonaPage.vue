<template>
  <div class="persona-page">
    <AppPageHeader title="AI 伴学" :description="meta.description">
      <template #actions>
        <div class="persona-page__voice-settings">
          <el-switch
            :model-value="voiceEnabled"
            active-text="青春语音"
            title="优先使用年轻自然的中文声线，并提高音高以增强学生感"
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
        <DigitalAvatar :mode="persona.mode" :state="persona.speechState" :avatar-key="avatarKey" size="lg" />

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
          :auto-move-enabled="autoMoveEnabled"
          :saving="persona.savingSettings"
          :disabled="!persona.overview"
          @select="handleSelectMode"
          @toggle-auto-move="handleToggleAutoMove"
        />

        <PersonaOverviewCards
          v-if="persona.overview"
          :data="persona.overview"
          :loading="persona.loading"
          :error="overviewError"
          @retry="persona.loadOverview(true)"
        />

        <CheckinCard
          v-if="persona.overview"
          :data="persona.overview"
          :days="persona.checkins"
          @open="dialogVisible = true"
        />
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
import { emitMouthPulse } from './lib/mouthBus'
import { isSpeechSynthesisSupported, speakText, stopSpeaking } from './lib/speech'
import { usePersonaStore } from '../../app/stores/persona'
import type { CheckinPayload, PersonaMode } from './types'

const route = useRoute()
const router = useRouter()
const persona = usePersonaStore()

const dialogVisible = ref(false)
const checkinError = ref('')
const ttsSupported = isSpeechSynthesisSupported()

const meta = computed(() => getModeMeta(persona.mode))
const greeting = computed(() => persona.greeting)
const avatarKey = computed(() => persona.settings?.avatarKey ?? 'student_hiyori')
const autoMoveEnabled = computed(() => persona.settings?.autoMoveEnabled ?? true)
const voiceEnabled = computed(() => persona.settings?.voiceEnabled ?? true)
const autoReadEnabled = computed(() => persona.settings?.autoRead ?? false)
/** 概览整体失败时才显示错误卡，数字人和模式区继续可用 */
const overviewError = computed(() =>
  persona.overview ? '' : persona.errorMessage,
)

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
  stopSpeaking()
  persona.setSpeechState('idle')
})

async function handleSelectMode(next: PersonaMode): Promise<void> {
  const ok = await persona.setMode(next)
  if (!ok) {
    ElMessage.error(persona.errorMessage || '模式切换失败，已恢复原模式')
    return
  }
  ElMessage.success(`已切换到${getModeMeta(next).name}`)
}

async function handleToggleAutoMove(enabled: boolean): Promise<void> {
  try {
    await persona.saveSettings({ autoMoveEnabled: enabled })
  } catch {
    ElMessage.error(persona.errorMessage || '自动巡游设置保存失败')
  }
}

async function handleToggleVoice(value: boolean | string | number): Promise<void> {
  const enabled = Boolean(value)
  try {
    await persona.saveSettings({ voiceEnabled: enabled })
    if (!enabled) stopSpeaking()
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

function handleReadGreeting(): void {
  const text = greeting.value || meta.value.fallbackGreeting
  speakText(text, {
    rate: persona.settings?.speechRate ?? 0.95,
    onStart: () => persona.setSpeechState('speaking'),
    onBoundary: emitMouthPulse,
    onEnd: () => persona.setSpeechState('idle'),
    onError: (message) => {
      persona.setSpeechState('idle')
      ElMessage.warning(message)
    },
  })
}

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
