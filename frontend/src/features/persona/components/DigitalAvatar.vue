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
    <AvatarFallback :mode="mode" :state="state" :size="size" />
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import AvatarFallback from './AvatarFallback.vue'
import { getModeMeta } from '../lib/persona.copy'
import type { PersonaMode, PersonaSpeechState } from '../types'

/**
 * 默认数字人入口：使用轻量、稳定、年轻化的校园学生 SVG。
 * Live2D 运行时与 Haru 资源仍保留在项目中作为可选扩展，但不再作为首屏默认形象，
 * 避免学校电脑无 WebGL / 无 Cubism Core 时退回通用头像，也避免职业装形象与考研学生气质不符。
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
const pixel = computed(() => PIXELS[props.size])
const modeLabel = computed(() => getModeMeta(props.mode).name)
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
