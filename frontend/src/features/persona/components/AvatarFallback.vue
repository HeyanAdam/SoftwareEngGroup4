<template>
  <div
    class="avatar-fallback"
    :class="[`avatar-fallback--${mode}`, `avatar-fallback--${state}`]"
    :style="{ '--avatar-color': meta.color, width: `${pixel}px`, height: `${pixel}px` }"
    role="img"
    :aria-label="ariaLabel"
  >
    <svg viewBox="0 0 120 120" class="avatar-fallback__svg" aria-hidden="true">
      <!-- 头发 -->
      <path
        d="M28 52c0-19 14-32 32-32s32 13 32 32c0 6-2 10-5 13-2-9-9-15-20-15H53c-11 0-18 6-20 15-3-3-5-7-5-13z"
        fill="var(--avatar-color)"
        opacity="0.85"
      />
      <!-- 脸 -->
      <ellipse cx="60" cy="62" rx="27" ry="29" fill="#fdece3" />
      <!-- 眼睛 -->
      <g class="avatar-fallback__eyes">
        <ellipse cx="50" cy="60" rx="3.4" ry="4.2" fill="#3c2f2a" />
        <ellipse cx="70" cy="60" rx="3.4" ry="4.2" fill="#3c2f2a" />
      </g>
      <!-- 嘴：speaking 时开合 -->
      <ellipse class="avatar-fallback__mouth" cx="60" cy="76" rx="7" ry="3" fill="#c4695f" />
      <!-- 状态标记 -->
      <circle class="avatar-fallback__halo" cx="60" cy="62" r="46" fill="none" stroke="var(--avatar-color)" stroke-width="2" />
    </svg>
    <span class="avatar-fallback__badge">{{ meta.name }}</span>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { getModeMeta, SPEECH_STATE_LABEL } from '../lib/persona.copy'
import type { PersonaMode, PersonaSpeechState } from '../types'

/**
 * 降级头像：没有 Cubism Core、没有模型、WebGL 不可用时顶上来。
 * 它不是废弃方案 —— 移动端和弱网下就是靠它保证「数字人这件事还在」。
 */
interface Props {
  mode: PersonaMode
  state: PersonaSpeechState
  /** 尺寸档位 */
  size?: 'sm' | 'md' | 'lg'
}

const props = withDefaults(defineProps<Props>(), { size: 'md' })

const PIXELS = { sm: 56, md: 120, lg: 200 } as const

const meta = computed(() => getModeMeta(props.mode))
const pixel = computed(() => PIXELS[props.size])
const ariaLabel = computed(
  () => `${meta.value.name}数字人，当前${SPEECH_STATE_LABEL[props.state]}`,
)
</script>

<style scoped>
.avatar-fallback {
  position: relative;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: color-mix(in srgb, var(--avatar-color) 12%, #fff);
  transition: background 240ms ease;
}

.avatar-fallback__svg {
  width: 100%;
  height: 100%;
}

.avatar-fallback__eyes {
  animation: blink 4.2s infinite;
  transform-origin: center 60px;
}

.avatar-fallback__mouth {
  transform-origin: center 76px;
  transition: transform 120ms ease;
}

.avatar-fallback--speaking .avatar-fallback__mouth {
  animation: talk 260ms infinite alternate;
}

.avatar-fallback__halo {
  opacity: 0;
  transform-origin: center;
}

.avatar-fallback--listening .avatar-fallback__halo {
  opacity: 0.7;
  animation: ripple 1.4s infinite;
}

.avatar-fallback--thinking .avatar-fallback__halo {
  opacity: 0.4;
  stroke-dasharray: 12 10;
  animation: spin 3s linear infinite;
}

.avatar-fallback__badge {
  position: absolute;
  bottom: -6px;
  padding: 1px 8px;
  border-radius: 999px;
  background: var(--avatar-color);
  color: #fff;
  font-size: 11px;
  white-space: nowrap;
}

@keyframes blink {
  0%, 92%, 100% { transform: scaleY(1); }
  95% { transform: scaleY(0.1); }
}

@keyframes talk {
  from { transform: scaleY(0.6); }
  to { transform: scaleY(2.2); }
}

@keyframes ripple {
  from { transform: scale(0.85); opacity: 0.8; }
  to { transform: scale(1.05); opacity: 0; }
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

@media (prefers-reduced-motion: reduce) {
  .avatar-fallback__eyes,
  .avatar-fallback__mouth,
  .avatar-fallback__halo {
    animation: none !important;
  }
}
</style>