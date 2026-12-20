<template>
  <div class="bubble" :style="{ '--bubble-color': meta.color }">
    <p class="bubble__text">{{ greeting || meta.fallbackGreeting }}</p>
    <div class="bubble__foot">
      <span class="bubble__state">{{ SPEECH_STATE_LABEL[state] }}</span>
      <el-button
        v-if="canSpeak"
        size="small"
        link
        type="primary"
        @click="emit('read')"
      >
        朗读问候
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
// [精读] 所属任务：AI 数字人（问候语气泡）。
// [精读] 文件定位：纯展示组件，显示 greeting（为空时回落当前模式的 fallbackGreeting）、状态中文标签、“朗读问候”按钮；按钮只 emit('read')，由 PersonaPage 调 speakText。
// [精读] 易混/边界：canSpeak 默认 false，只有父组件确认浏览器支持 speechSynthesis 才渲染按钮；这里不判断设置里的 voiceEnabled。
import { computed } from 'vue'
import { getModeMeta, SPEECH_STATE_LABEL } from '../lib/persona.copy'
import type { PersonaMode, PersonaSpeechState } from '../types'

interface Props {
  greeting: string
  mode: PersonaMode
  state: PersonaSpeechState
  /** 浏览器不支持语音合成时由父组件传 false，按钮直接不渲染 */
  canSpeak?: boolean
}

const props = withDefaults(defineProps<Props>(), { canSpeak: false })
const emit = defineEmits<{ read: [] }>()

const meta = computed(() => getModeMeta(props.mode))
</script>

<style scoped>
.bubble {
  position: relative;
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid color-mix(in srgb, var(--bubble-color) 30%, #fff);
  background: color-mix(in srgb, var(--bubble-color) 6%, #fff);
}

.bubble__text {
  margin: 0;
  font-size: 14px;
  line-height: 1.7;
  color: var(--el-text-color-primary);
}

.bubble__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}

.bubble__state {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>