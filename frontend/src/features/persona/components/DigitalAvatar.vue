<template>
  <div
    class="digital-avatar"
    :class="[`digital-avatar--${mode}`, `digital-avatar--${state}`]"
    :style="{ '--avatar-color': meta.color, width: `${pixel}px`, height: `${pixel}px` }"
    role="img"
    :aria-label="ariaLabel"
  >
    <svg viewBox="0 0 120 120" class="digital-avatar__svg" aria-hidden="true">
      <!-- 头发 -->
      <path
        d="M28 52c0-19 14-32 32-32s32 13 32 32c0 6-2 10-5 13-2-9-9-15-20-15H53c-11 0-18 6-20 15-3-3-5-7-5-13z"
        fill="var(--avatar-color)"
        opacity="0.85"
      />
      <!-- 脸 -->
      <ellipse cx="60" cy="62" rx="27" ry="29" fill="#fdece3" />
      <!-- 眼睛 -->
      <g class="digital-avatar__eyes">
        <ellipse cx="50" cy="60" rx="3.4" ry="4.2" fill="#3c2f2a" />
        <ellipse cx="70" cy="60" rx="3.4" ry="4.2" fill="#3c2f2a" />
      </g>
      <!-- 嘴：speaking 时开合 -->
      <ellipse class="digital-avatar__mouth" cx="60" cy="76" rx="7" ry="3" fill="#c4695f" />
      <!-- 状态标记 -->
      <circle class="digital-avatar__halo" cx="60" cy="62" r="46" fill="none" stroke="var(--avatar-color)" stroke-width="2" />
    </svg>
    <span class="digital-avatar__badge">{{ meta.name }}</span>
  </div>
</template>

<script setup lang="ts">
// [精读] 所属任务：AI 数字人（数字人形象组件，全站唯一实现）。
// [精读] 文件定位：纯展示组件，不碰接口/Store/语音；输入只有 mode + state + size，输出是 SVG 表情与角标。
// [精读] 答辩要点：没有 WebGL / Live2D / 模型文件，形象是内联 SVG（头发+脸+眼睛+嘴+光环），三模式靠 CSS 变量 --avatar-color 换主色，三状态靠 class digital-avatar--{state} 切动画：idle 眨眼 blink、thinking 光环旋转 spin、speaking 嘴型开合 talk。
// [精读] 易混：主色来自 persona.copy.ts 的 getModeMeta(mode).color，不是后端下发；aria-label 把模式名+状态中文拼出来，动画不是唯一表达。
// [精读] 边界：系统开启 prefers-reduced-motion 时三段动画全部关掉（样式最后一段），形象仍在但不眨眼不动嘴。
import { computed } from 'vue'
import { getModeMeta, SPEECH_STATE_LABEL } from '../lib/persona.copy'
import type { PersonaMode, PersonaSpeechState } from '../types'

/**
 * 数字人形象（唯一实现）：SVG + CSS 状态动画，不依赖 WebGL / Live2D 模型。
 * 三种模式用主色、状态用动画区分：待机眨眼、思考旋转光环、说话嘴型开合。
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
.digital-avatar {
  position: relative;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: color-mix(in srgb, var(--avatar-color) 12%, #fff);
  transition: background 240ms ease;
}

.digital-avatar__svg {
  width: 100%;
  height: 100%;
}

.digital-avatar__eyes {
  animation: blink 4.2s infinite;
  transform-origin: center 60px;
}

.digital-avatar__mouth {
  transform-origin: center 76px;
  transition: transform 120ms ease;
}

.digital-avatar--speaking .digital-avatar__mouth {
  animation: talk 260ms infinite alternate;
}

.digital-avatar__halo {
  opacity: 0;
  transform-origin: center;
}

.digital-avatar--thinking .digital-avatar__halo {
  opacity: 0.4;
  stroke-dasharray: 12 10;
  animation: spin 3s linear infinite;
}

.digital-avatar__badge {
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

@keyframes spin {
  to { transform: rotate(360deg); }
}

@media (prefers-reduced-motion: reduce) {
  .digital-avatar__eyes,
  .digital-avatar__mouth,
  .digital-avatar__halo {
    animation: none !important;
  }
}
</style>
