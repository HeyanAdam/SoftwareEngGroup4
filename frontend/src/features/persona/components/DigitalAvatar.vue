<template>
  <div
    class="digital-avatar"
    :class="[`digital-avatar--${mode}`, `digital-avatar--${size}`]"
    :style="{ width: `${pixel}px`, height: `${pixel}px` }"
  >
    <span class="digital-avatar__aura" aria-hidden="true"></span>
    <span v-if="size !== 'sm'" class="digital-avatar__mode-badge" aria-hidden="true">
      {{ modeLabel }}
    </span>

    <div
      v-show="live2dActive"
      ref="hostRef"
      class="digital-avatar__stage"
      :aria-hidden="!live2dActive"
    ></div>
    <AvatarFallback v-if="!live2dActive" :mode="mode" :state="state" :size="size" />
    <p v-if="hint" class="digital-avatar__hint">{{ hint }}</p>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import AvatarFallback from './AvatarFallback.vue'
import { getModeMeta } from '../lib/persona.copy'
import { onMouthPulse } from '../lib/mouthBus'
import type { PersonaLive2DRuntime } from '../live2d/live2d.runtime'
import type { PersonaMode, PersonaSpeechState } from '../types'

interface Props {
  mode: PersonaMode
  state: PersonaSpeechState
  avatarKey?: string
  size?: 'sm' | 'md' | 'lg'
}

const props = withDefaults(defineProps<Props>(), {
  avatarKey: 'student_hiyori',
  size: 'md',
})

const PIXELS = { sm: 88, md: 160, lg: 240 } as const
const pixel = computed(() => PIXELS[props.size])
const modeLabel = computed(() => getModeMeta(props.mode).name)

const hostRef = ref<HTMLDivElement | null>(null)
const live2dActive = ref(false)
const hint = ref('')

let runtime: PersonaLive2DRuntime | null = null
let resizeObserver: ResizeObserver | null = null
let stopMouthPulse: (() => void) | null = null

function measure(): number {
  const host = hostRef.value
  return Math.round(host && host.clientWidth > 0 ? host.clientWidth : PIXELS[props.size])
}

function syncSize(): void {
  if (!runtime || !live2dActive.value) return
  const side = measure()
  runtime.resize(side, side)
}

onMounted(async () => {
  const host = hostRef.value
  if (!host) return
  try {
    const { PersonaLive2DRuntime: Runtime } = await import('../live2d/live2d.runtime')
    runtime = new Runtime()
    const side = measure()
    const ok = await runtime.init({
      host,
      avatarKey: props.avatarKey,
      mode: props.mode,
      state: props.state,
      width: side,
      height: side,
    })
    live2dActive.value = ok
    hint.value = ok ? '' : runtime.error
    if (!ok) {
      runtime.destroy()
      runtime = null
      return
    }
    stopMouthPulse = onMouthPulse(() => runtime?.pulseMouth())
    if (typeof ResizeObserver !== 'undefined') {
      resizeObserver = new ResizeObserver(syncSize)
      resizeObserver.observe(host)
    }
  } catch (error) {
    live2dActive.value = false
    hint.value = error instanceof Error ? error.message : '数字人加载失败，已切换为静态学生形象'
    runtime?.destroy()
    runtime = null
  }
})

watch(
  () => props.mode,
  (mode) => runtime?.setMode(mode),
)

watch(
  () => props.state,
  (state) => runtime?.setState(state),
)

onBeforeUnmount(() => {
  stopMouthPulse?.()
  stopMouthPulse = null
  resizeObserver?.disconnect()
  resizeObserver = null
  runtime?.destroy()
  runtime = null
})
</script>

<style scoped>
.digital-avatar {
  position: relative;
  display: grid;
  place-items: center;
  isolation: isolate;
  overflow: visible;
  --avatar-accent: #e6a23c;
  --avatar-aura: rgb(230 162 60 / 24%);
}

.digital-avatar--scholar {
  --avatar-accent: #3f9c5a;
  --avatar-aura: rgb(63 156 90 / 24%);
}

.digital-avatar--gentle {
  --avatar-accent: #e6a23c;
  --avatar-aura: rgb(230 162 60 / 25%);
}

.digital-avatar--strict {
  --avatar-accent: #e05a4f;
  --avatar-aura: rgb(224 90 79 / 24%);
}

.digital-avatar__aura {
  position: absolute;
  z-index: -1;
  width: 84%;
  height: 84%;
  border-radius: 50%;
  background: radial-gradient(circle, var(--avatar-aura) 0%, transparent 70%);
  transition: background 240ms ease;
  animation: avatar-aura-breathe 3.2s ease-in-out infinite;
}

.digital-avatar--scholar .digital-avatar__aura {
  animation-duration: 2.1s;
}

.digital-avatar--strict .digital-avatar__aura {
  animation-duration: 2.6s;
  box-shadow: 0 0 0 1px color-mix(in srgb, var(--avatar-accent) 24%, transparent);
}

.digital-avatar__stage {
  width: 100%;
  height: 100%;
  overflow: hidden;
}

.digital-avatar__mode-badge {
  position: absolute;
  z-index: 3;
  right: 4px;
  bottom: 4px;
  padding: 2px 9px;
  border: 1px solid color-mix(in srgb, var(--avatar-accent) 42%, #fff);
  border-radius: 999px;
  color: var(--avatar-accent);
  background: rgb(255 255 255 / 94%);
  box-shadow: 0 3px 10px rgb(31 45 36 / 10%);
  font-size: 11px;
  font-weight: 650;
  line-height: 18px;
  pointer-events: none;
}

.digital-avatar__hint {
  position: absolute;
  bottom: -18px;
  z-index: 4;
  width: 100%;
  margin: 0;
  text-align: center;
  font-size: 11px;
  line-height: 1.4;
  color: var(--el-text-color-secondary);
}

@keyframes avatar-aura-breathe {
  0%,
  100% {
    opacity: 0.65;
    transform: scale(0.94);
  }

  50% {
    opacity: 1;
    transform: scale(1.08);
  }
}

@media (prefers-reduced-motion: reduce) {
  .digital-avatar__aura {
    animation: none;
  }
}
</style>
