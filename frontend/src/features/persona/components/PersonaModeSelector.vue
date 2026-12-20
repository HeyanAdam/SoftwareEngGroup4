<template>
  <section class="mode">
    <h3 class="mode__title">伴学风格</h3>
    <p class="mode__tip">切换后下一次 AI 答疑会直接换风格，不需要重新登录。</p>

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
  </section>
</template>

<script setup lang="ts">
// [精读] 所属任务：AI 数字人（模式选择器）。
// [精读] 文件定位：遍历 PERSONA_MODES 渲染三张卡（不用下拉），受控组件——current 来自 Store，点击只 emit('select', mode)，本组件不调接口。
// [精读] 答辩要点：点击后整个 radio 组 disabled、仅 pending 那张卡转 loading；成功失败由 PersonaPage/Store 用服务端结果刷新或提示，本组件不乐观改 current。
// [精读] 易混：pending 只是本地“正在提交哪一张”的视觉标记，不是当前生效模式；saving 由父组件传 persona.savingSettings。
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
  saving?: boolean
  disabled?: boolean
}

const props = withDefaults(defineProps<Props>(), { saving: false, disabled: false })

const emit = defineEmits<{
  select: [mode: PersonaMode]
}>()

const pending = ref<PersonaMode | null>(null)

function handleSelect(mode: PersonaMode): void {
  if (props.saving || props.disabled || mode === props.current) return
  pending.value = mode
  emit('select', mode)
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

.is-loading {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  to { transform: rotate(360deg); }
}
</style>