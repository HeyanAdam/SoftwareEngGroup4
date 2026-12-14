<template>
  <div
    class="student-avatar"
    :class="[`student-avatar--${mode}`, `student-avatar--${state}`]"
    :style="{ '--student-accent': meta.color }"
    role="img"
    :aria-label="ariaLabel"
  >
    <svg viewBox="0 0 240 260" class="student-avatar__svg" aria-hidden="true">
      <g class="student-avatar__shadow">
        <ellipse cx="120" cy="250" rx="74" ry="10" fill="var(--student-accent)" opacity="0.14" />
      </g>

      <g class="student-avatar__character">
        <!-- 双肩包背带 -->
        <path
          d="M73 184 C59 192 50 211 49 243 L63 246 C65 219 72 203 84 194 Z"
          fill="#4f7480"
        />
        <path
          d="M167 184 C181 192 190 211 191 243 L177 246 C175 219 168 203 156 194 Z"
          fill="#4f7480"
        />
        <path d="M64 205 L73 207 L71 218 L62 216 Z" fill="#ffdc83" />
        <path d="M176 205 L167 207 L169 218 L178 216 Z" fill="#ffdc83" />

        <!-- 卫衣 -->
        <path
          d="M39 259 C42 216 65 190 94 178 L146 178 C176 190 198 216 201 259 Z"
          fill="var(--student-accent)"
        />
        <path
          d="M39 259 C42 224 57 201 76 188 C69 210 67 234 68 259 Z"
          fill="#ffffff"
          opacity="0.18"
        />
        <path
          d="M146 178 C176 190 198 216 201 259 L177 259 C178 226 169 198 146 178 Z"
          fill="#1f3b3e"
          opacity="0.10"
        />

        <!-- 帽子与领口 -->
        <path
          d="M81 184 C90 166 105 158 120 158 C136 158 152 167 160 184 C150 194 137 199 120 199 C103 199 90 194 81 184 Z"
          fill="#ffffff"
          opacity="0.92"
        />
        <path
          d="M91 181 C99 173 109 169 120 169 C132 169 142 174 150 182 C142 188 132 191 120 191 C108 191 98 188 91 181 Z"
          fill="var(--student-accent)"
          opacity="0.18"
        />

        <!-- 抽绳 -->
        <path d="M107 190 C105 207 106 218 107 231" fill="none" stroke="#fff" stroke-width="4" stroke-linecap="round" />
        <path d="M133 190 C135 205 134 218 133 231" fill="none" stroke="#fff" stroke-width="4" stroke-linecap="round" />
        <circle cx="107" cy="233" r="3.2" fill="#fff" />
        <circle cx="133" cy="233" r="3.2" fill="#fff" />

        <!-- 卫衣口袋 -->
        <path
          d="M83 229 C96 225 144 225 157 229 L165 251 L75 251 Z"
          fill="#ffffff"
          opacity="0.18"
        />
        <path
          d="M83 229 C96 225 144 225 157 229"
          fill="none"
          stroke="#ffffff"
          stroke-width="2.2"
          stroke-linecap="round"
          opacity="0.72"
        />

        <!-- 校园徽章 -->
        <circle cx="158" cy="218" r="13" fill="#fff" stroke="var(--student-accent)" stroke-width="3" />
        <path d="M151 216 H163 V224 H151 Z" fill="var(--student-accent)" opacity="0.85" />
        <path d="M158 216 V224" stroke="#fff" stroke-width="1.5" />
        <path d="M154 213 L158 210 L162 213" fill="none" stroke="var(--student-accent)" stroke-width="1.8" stroke-linecap="round" />

        <!-- 脖子 -->
        <path d="M105 153 L105 181 C109 188 131 188 135 181 L135 153 Z" fill="#f3cbb6" />

        <!-- 后发与侧发 -->
        <path
          d="M65 123 C62 83 83 48 121 47 C162 46 180 82 174 124 C172 140 166 153 158 160 L159 111 C152 97 141 87 130 82 C115 99 90 104 76 96 L77 151 C75 139 69 132 65 123 Z"
          fill="#332b38"
        />
        <path
          d="M66 121 C57 137 58 157 68 169 C72 151 74 134 78 118 Z"
          fill="#332b38"
        />
        <path
          d="M173 119 C180 137 178 153 169 165 C168 147 165 131 159 116 Z"
          fill="#332b38"
        />

        <!-- 耳朵 -->
        <ellipse cx="72" cy="128" rx="9" ry="13" fill="#f5cfbb" />
        <ellipse cx="168" cy="128" rx="9" ry="13" fill="#f5cfbb" />

        <!-- 脸 -->
        <path
          d="M77 109 C78 80 95 65 121 65 C148 65 164 83 164 113 L163 137 C160 160 144 175 120 175 C96 175 80 160 77 137 Z"
          fill="#ffe6d5"
        />

        <!-- 刘海 -->
        <path
          d="M75 102 C77 74 96 56 124 56 C153 56 169 78 166 106 C157 93 145 85 132 82 C119 98 98 103 82 94 C79 98 77 101 75 102 Z"
          fill="#3b303f"
        />
        <path
          d="M124 56 C144 58 160 72 166 92 C154 78 140 70 125 67 Z"
          fill="#514257"
          opacity="0.72"
        />
        <path
          d="M91 83 C102 78 115 72 126 64 C118 78 107 88 92 92 Z"
          fill="#514257"
          opacity="0.66"
        />

        <!-- 发夹 -->
        <path d="M147 75 L154 69 L160 76 L153 81 Z" fill="#ffd56a" />
        <circle cx="153.5" cy="75" r="2.2" fill="#fff4c2" />

        <!-- 耳机头梁 -->
        <path
          d="M66 111 C63 64 85 43 121 43 C158 43 180 66 175 112"
          fill="none"
          stroke="#fff7e7"
          stroke-width="11"
          stroke-linecap="round"
        />
        <path
          d="M66 111 C63 64 85 43 121 43 C158 43 180 66 175 112"
          fill="none"
          stroke="var(--student-accent)"
          stroke-width="3"
          stroke-linecap="round"
          opacity="0.75"
        />

        <!-- 左右耳罩 -->
        <g class="student-avatar__headphone student-avatar__headphone--left">
          <rect x="54" y="104" width="19" height="43" rx="9.5" fill="#fff7e7" stroke="var(--student-accent)" stroke-width="3" />
          <rect x="60" y="111" width="7" height="29" rx="3.5" fill="var(--student-accent)" opacity="0.68" />
        </g>
        <g class="student-avatar__headphone student-avatar__headphone--right">
          <rect x="167" y="104" width="19" height="43" rx="9.5" fill="#fff7e7" stroke="var(--student-accent)" stroke-width="3" />
          <rect x="173" y="111" width="7" height="29" rx="3.5" fill="var(--student-accent)" opacity="0.68" />
        </g>

        <!-- 眉毛 -->
        <path d="M91 108 Q101 104 111 108" fill="none" stroke="#4a3943" stroke-width="3.2" stroke-linecap="round" />
        <path d="M130 108 Q140 104 150 108" fill="none" stroke="#4a3943" stroke-width="3.2" stroke-linecap="round" />

        <!-- 圆框眼镜 -->
        <g class="student-avatar__glasses" fill="none" stroke="#45626d" stroke-width="3.2">
          <circle cx="101" cy="124" r="16" fill="#ffffff" fill-opacity="0.16" />
          <circle cx="140" cy="124" r="16" fill="#ffffff" fill-opacity="0.16" />
          <path d="M117 124 Q120 120 124 124" />
          <path d="M85 122 L75 119" />
          <path d="M156 122 L166 119" />
        </g>

        <!-- 眼睛 -->
        <g class="student-avatar__eyes">
          <ellipse cx="101" cy="125" rx="4.1" ry="5.3" fill="#342a32" />
          <ellipse cx="140" cy="125" rx="4.1" ry="5.3" fill="#342a32" />
          <circle cx="102.3" cy="123.3" r="1.4" fill="#fff" />
          <circle cx="141.3" cy="123.3" r="1.4" fill="#fff" />
        </g>

        <!-- 腮红与鼻子 -->
        <ellipse cx="90" cy="143" rx="9" ry="4.5" fill="#f3a6a1" opacity="0.25" />
        <ellipse cx="151" cy="143" rx="9" ry="4.5" fill="#f3a6a1" opacity="0.25" />
        <path d="M119 137 Q120 142 124 143" fill="none" stroke="#d59a8b" stroke-width="2.2" stroke-linecap="round" />

        <!-- 微笑嘴型 -->
        <g class="student-avatar__mouth">
          <path d="M109 152 Q120 162 132 152" fill="none" stroke="#b75f63" stroke-width="3.2" stroke-linecap="round" />
        </g>

        <!-- 倾听声波 -->
        <g class="student-avatar__sound-waves" fill="none" stroke="var(--student-accent)" stroke-width="3" stroke-linecap="round">
          <path d="M184 112 Q190 128 184 144" />
          <path d="M193 105 Q203 128 193 151" />
        </g>

        <!-- 思考气泡 -->
        <g class="student-avatar__thoughts" fill="var(--student-accent)">
          <circle cx="183" cy="83" r="4" />
          <circle cx="194" cy="70" r="6" />
          <circle cx="208" cy="53" r="9" />
        </g>

        <!-- 课本装饰 -->
        <g class="student-avatar__book">
          <path d="M28 229 Q40 224 51 231 Q62 224 74 229 L70 248 Q59 244 50 250 Q40 244 29 248 Z" fill="#fffdf7" stroke="#e7d8c1" stroke-width="1.5" />
          <path d="M51 231 V249" stroke="#d8c7ad" stroke-width="2" />
          <path d="M35 234 Q41 232 46 234 M55 234 Q61 232 67 234" fill="none" stroke="var(--student-accent)" stroke-width="1.8" stroke-linecap="round" opacity="0.68" />
        </g>
      </g>
    </svg>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { getModeMeta, SPEECH_STATE_LABEL } from '../lib/persona.copy'
import type { PersonaMode, PersonaSpeechState } from '../types'

/**
 * 默认数字人：大学生学习搭子。
 * 采用代码原生 SVG，校园卫衣、耳机、圆框眼镜、双肩包和课本元素更贴近考研学生；
 * 待机、倾听、思考和说话状态仍由同一套 CSS 动画驱动。
 */
interface Props {
  mode: PersonaMode
  state: PersonaSpeechState
  size?: 'sm' | 'md' | 'lg'
}

const props = withDefaults(defineProps<Props>(), { size: 'md' })
const meta = computed(() => getModeMeta(props.mode))
const ariaLabel = computed(
  () => `青春学生形象的数字人，${meta.value.name}，当前${SPEECH_STATE_LABEL[props.state]}`,
)
</script>

<style scoped>
.student-avatar {
  position: relative;
  width: 100%;
  height: 100%;
  overflow: visible;
  --student-accent: #3f9c5a;
}

.student-avatar__svg {
  display: block;
  width: 100%;
  height: 100%;
  overflow: visible;
}

.student-avatar__character {
  transform-origin: 120px 250px;
  animation: student-breathe 3.8s ease-in-out infinite;
}

.student-avatar--scholar .student-avatar__character {
  animation-duration: 2.7s;
}

.student-avatar--strict .student-avatar__character {
  animation-duration: 3.2s;
}

.student-avatar__eyes {
  transform-origin: 120px 125px;
  animation: student-blink 4.4s infinite;
}

.student-avatar__mouth {
  transform-origin: 120px 157px;
}

.student-avatar__sound-waves,
.student-avatar__thoughts {
  opacity: 0;
  transform-origin: 182px 128px;
}

.student-avatar__headphone {
  transform-box: fill-box;
  transform-origin: center;
}

.student-avatar__book {
  transform-origin: 50px 240px;
  animation: student-book-float 4.2s ease-in-out infinite;
}

.student-avatar--listening .student-avatar__headphone--left {
  animation: student-headphone-pulse 1.1s ease-in-out infinite;
}

.student-avatar--listening .student-avatar__headphone--right {
  animation: student-headphone-pulse 1.1s 180ms ease-in-out infinite;
}

.student-avatar--listening .student-avatar__sound-waves {
  opacity: 0.85;
  animation: student-sound-wave 1.2s ease-out infinite;
}

.student-avatar--listening .student-avatar__character {
  animation: student-listen 1.8s ease-in-out infinite;
}

.student-avatar--thinking .student-avatar__eyes {
  animation: none;
  transform: translate(2px, -2px);
}

.student-avatar--thinking .student-avatar__thoughts {
  opacity: 0.82;
  animation: student-think 1.8s ease-in-out infinite;
}

.student-avatar--thinking .student-avatar__character {
  animation: student-thinking 2.4s ease-in-out infinite;
}

.student-avatar--speaking .student-avatar__mouth {
  animation: student-talk 230ms ease-in-out infinite alternate;
}

.student-avatar--speaking .student-avatar__character {
  animation: student-speaking 900ms ease-in-out infinite;
}

@keyframes student-breathe {
  0%,
  100% { transform: translateY(0) scaleY(1); }
  50% { transform: translateY(-2px) scaleY(1.008); }
}

@keyframes student-blink {
  0%, 91%, 100% { transform: scaleY(1); }
  94% { transform: scaleY(0.12); }
}

@keyframes student-talk {
  from { transform: scaleY(0.65) scaleX(0.94); }
  to { transform: scaleY(1.75) scaleX(1.04); }
}

@keyframes student-book-float {
  0%, 100% { transform: translateY(0) rotate(-2deg); }
  50% { transform: translateY(-3px) rotate(1deg); }
}

@keyframes student-listen {
  0%, 100% { transform: rotate(-1.5deg); }
  50% { transform: rotate(1.5deg); }
}

@keyframes student-thinking {
  0%, 100% { transform: translateY(0) rotate(-1deg); }
  50% { transform: translateY(-3px) rotate(1.4deg); }
}

@keyframes student-speaking {
  0%, 100% { transform: translateY(0) scaleY(1); }
  50% { transform: translateY(-3px) scaleY(1.012); }
}

@keyframes student-headphone-pulse {
  0%, 100% { transform: scale(1); }
  50% { transform: scale(1.1); }
}

@keyframes student-sound-wave {
  from { transform: scale(0.86); opacity: 0.88; }
  to { transform: scale(1.12); opacity: 0; }
}

@keyframes student-think {
  0%, 100% { transform: translateY(0); opacity: 0.45; }
  50% { transform: translateY(-3px); opacity: 0.95; }
}

@media (prefers-reduced-motion: reduce) {
  .student-avatar__character,
  .student-avatar__eyes,
  .student-avatar__mouth,
  .student-avatar__book,
  .student-avatar__headphone,
  .student-avatar__sound-waves,
  .student-avatar__thoughts {
    animation: none !important;
  }
}
</style>
