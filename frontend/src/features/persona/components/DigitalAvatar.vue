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
    <!-- Live2D 画布容器：runtime 自己往里 append canvas -->
    <div
      v-show="live2dActive"
      ref="hostRef"
      class="digital-avatar__stage"
      :class="{ 'digital-avatar__stage--hidden': !live2dActive }"
      :aria-hidden="!live2dActive"
    ></div>

    <!-- 降级：无 WebGL / 无 Cubism Core / 模型 404 -->
    <AvatarFallback v-if="!live2dActive" :mode="mode" :state="state" :size="size" />

    <p v-if="hint" class="digital-avatar__hint">{{ hint }}</p>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import AvatarFallback from './AvatarFallback.vue'
import { onMouthPulse } from '../lib/mouthBus'
import { getModeMeta } from '../lib/persona.copy'
import type { PersonaLive2DRuntime } from '../live2d/live2d.runtime'
import type { PersonaMode, PersonaSpeechState } from '../types'

/**
 * 数字人渲染器
 *
 * 生命周期：
 * 1. 挂载时才动态 import runtime（pixi + Live2D 不进首屏包）；
 * 2. init 失败（WebGL 关闭、缺 Cubism Core、模型 404）→ 切 AvatarFallback，页面不白屏；
 * 3. 卸载时 destroy 并断开观察器，避免频繁切路由泄漏 WebGL context。
 *
 * 注意：同一时刻页面上只会有一个可见实例（/persona 打开时桌宠会隐藏），
 * 所以不做跨路由的 canvas 复用；切页会重建模型，纹理走浏览器缓存。
 */
interface Props {
  mode: PersonaMode
  state: PersonaSpeechState
  avatarKey?: string
  size?: 'sm' | 'md' | 'lg'
}

const props = withDefaults(defineProps<Props>(), {
  avatarKey: 'avatar_01',
  size: 'md',
})

const PIXELS = { sm: 88, md: 160, lg: 240 } as const

const hostRef = ref<HTMLDivElement | null>(null)
const live2dActive = ref(false)
const hint = ref('')

let runtime: PersonaLive2DRuntime | null = null
let resizeObserver: ResizeObserver | null = null
let stopMouthPulse: (() => void) | null = null

const pixel = computed(() => PIXELS[props.size])
const modeLabel = computed(() => getModeMeta(props.mode).name)

function measure(): number {
  const host = hostRef.value
  const size = host && host.clientWidth > 0 ? host.clientWidth : PIXELS[props.size]
  return Math.round(size)
}

function syncSize(): void {
  if (!runtime || !live2dActive.value) return
  const side = measure()
  runtime.resize(side, side)
}

onMounted(async () => {
  const host = hostRef.value
  if (!host) return
  const { PersonaLive2DRuntime: Runtime } = await import('../live2d/live2d.runtime')
  runtime = new Runtime()
  const side = Math.round(host.clientWidth || PIXELS[props.size])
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
  width: 78%;
  height: 78%;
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

.digital-avatar__mode-badge {
  position: absolute;
  z-index: 2;
  right: 4px;
  bottom: 4px;
  padding: 2px 8px;
  border: 1px solid color-mix(in srgb, var(--avatar-accent) 42%, #fff);
  border-radius: 999px;
  color: var(--avatar-accent);
  background: rgb(255 255 255 / 92%);
  box-shadow: 0 3px 10px rgb(31 45 36 / 10%);
  font-size: 11px;
  font-weight: 650;
  line-height: 18px;
  pointer-events: none;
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

.digital-avatar__stage {
  width: 100%;
  height: 100%;
  overflow: hidden;
}

.digital-avatar__stage--hidden {
  display: none;
}

.digital-avatar__hint {
  position: absolute;
  bottom: -18px;
  margin: 0;
  width: 100%;
  text-align: center;
  font-size: 11px;
  line-height: 1.4;
  color: var(--el-text-color-secondary);
}
</style>
