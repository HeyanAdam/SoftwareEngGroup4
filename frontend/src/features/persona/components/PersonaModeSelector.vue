<template>
  <section class="mode">
    <h3 class="mode__title">伴学风格</h3>
    <p class="mode__tip">切换后数字人的姿态、光环和下一次 AI 答疑会立即变化。</p>

    <div class="mode__list" role="radiogroup" aria-label="伴学风格">
      <button
        v-for="item in PERSONA_MODES"
        :key="item.mode"
        type="button"
        role="radio"
        class="mode__card"
        :class="{ 'mode__card--active': item.mode === current }"
        :style="{ '--mode-color': item.color }"
        :aria-checked="item.mode === current"
        :disabled="disabled || saving"
        @click="handleSelect(item.mode)"
      >
        <span class="mode__name">
          {{ item.name }}
          <el-icon v-if="saving && pending === item.mode" class="mode__loading is-loading">
            <Loading />
          </el-icon>
        </span>
        <span class="mode__desc">{{ item.description }}</span>
      </button>
    </div>

    <div class="mode__switch">
      <div>
        <p class="mode__switch-title">自动巡游</p>
        <p class="mode__switch-desc">在 AI 伴学完整页之外，悬浮桌宠会空闲时缓慢巡游</p>
      </div>
      <el-switch
        :model-value="autoMoveEnabled"
        :loading="saving"
        :disabled="disabled"
        @update:model-value="handleToggleAutoMove"
      />
    </div>
  </section>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { Loading } from '@element-plus/icons-vue'
import { PERSONA_MODES } from '../lib/persona.copy'
import type { PersonaMode } from '../types'

/**
 * 模式选择器：三张卡不用下拉框，因为用户要能直接看到三者的差别。
 * 交互规则：点击后禁用整组 + 单卡 loading，成功后由父组件用服务端返回值刷新；
 * 失败由父组件回滚并提示，这里不假装成功。
 */
interface Props {
  current: PersonaMode
  autoMoveEnabled: boolean
  saving?: boolean
  disabled?: boolean
}

const props = withDefaults(defineProps<Props>(), { saving: false, disabled: false })

const emit = defineEmits<{
  select: [mode: PersonaMode]
  'toggle-auto-move': [enabled: boolean]
}>()

const pending = ref<PersonaMode | null>(null)

function handleSelect(mode: PersonaMode): void {
  if (props.saving || props.disabled || mode === props.current) return
  pending.value = mode
  emit('select', mode)
}

function handleToggleAutoMove(value: boolean | string | number): void {
  if (props.saving || props.disabled) return
  emit('toggle-auto-move', Boolean(value))
}
</script>

<style scoped>
.mode__title {
  margin: 0;
  font-size: 15px;
}

.mode__tip {
  margin: 4px 0 12px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.mode__list {
  display: grid;
  gap: 10px;
}

.mode__card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px 14px;
  border: 1px solid var(--el-border-color);
  border-left: 4px solid var(--mode-color);
  border-radius: 8px;
  background: #fff;
  text-align: left;
  cursor: pointer;
  transition: background 160ms ease, border-color 160ms ease;
}

.mode__card:hover:not(:disabled) {
  background: color-mix(in srgb, var(--mode-color) 6%, #fff);
}

.mode__card--active {
  border-color: var(--mode-color);
  background: color-mix(in srgb, var(--mode-color) 10%, #fff);
}

.mode__card:disabled {
  cursor: not-allowed;
  opacity: 0.75;
}

.mode__name {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 600;
  color: var(--mode-color);
}

.mode__desc {
  font-size: 12px;
  color: var(--el-text-color-regular);
}

.mode__switch {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px dashed var(--el-border-color-light);
}

.mode__switch-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
}

.mode__switch-desc {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.is-loading {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  to { transform: rotate(360deg); }
}
</style>
