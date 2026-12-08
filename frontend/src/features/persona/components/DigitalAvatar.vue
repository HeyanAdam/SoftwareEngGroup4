<template>
  <div class="digital-avatar" :style="{ width: `${pixel}px`, height: `${pixel}px` }">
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