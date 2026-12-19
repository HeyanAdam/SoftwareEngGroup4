<template>
  <div
    class="search-box"
    @keydown.down.prevent="moveActive(1)"
    @keydown.up.prevent="moveActive(-1)"
    @keydown.enter.prevent="handleEnter"
    @keydown.esc="closePanel"
  >
    <div class="search-box__field">
      <el-input
        :model-value="modelValue"
        :placeholder="placeholder"
        :maxlength="maxlength"
        :disabled="disabled"
        size="large"
        clearable
        role="combobox"
        aria-label="搜索课程资料"
        :aria-expanded="panelVisible ? 'true' : 'false'"
        aria-autocomplete="list"
        aria-controls="search-suggestion-list"
        @update:model-value="handleInput"
        @clear="handleClear"
        @focus="handleFocus"
        @blur="handleBlur"
      />
      <el-button
        class="search-box__submit"
        type="primary"
        size="large"
        :loading="submitting"
        @click="handleSubmit"
      >
        搜索
      </el-button>
    </div>

    <SearchSuggestionList
      v-if="panelVisible"
      id="search-suggestion-list"
      :items="suggestions"
      :active-index="activeIndex"
      :loading="suggestionLoading"
      @select="handleSelect"
      @hover="activeIndex = $event"
      @close="closePanel"
    />
  </div>
</template>

<script setup lang="ts">
// [精读] 所属任务：全文检索（搜索输入框组件）。
// [精读] 定位：受控组件（modelValue + update:modelValue）；只处理输入/提交/联想项选择与键盘上下/回车/ESC，不发起任何请求——联想防抖与请求都在 SearchPage。
// [精读] 易混：回车优先选中当前键盘高亮的联想项，没有高亮项才提交原始输入；面板只在聚焦且有联想或加载中时显示。
import { computed, ref, watch } from 'vue'
import SearchSuggestionList from '../SearchSuggestionList.vue'
import type { SuggestionItem } from '../search.types'

/**
 * 搜索框：输入、回车/按钮提交、联想下拉与键盘上下选择（契约 §5.2）
 * 联想请求由页面统一防抖，本组件只负责交互与可访问性。
 */
const props = withDefaults(
  defineProps<{
    modelValue: string
    suggestions?: SuggestionItem[]
    suggestionLoading?: boolean
    submitting?: boolean
    disabled?: boolean
    placeholder?: string
    maxlength?: number
  }>(),
  {
    suggestions: () => [],
    suggestionLoading: false,
    submitting: false,
    disabled: false,
    placeholder: '搜索知识点、资料或题目，例如：拉格朗日中值定理',
    maxlength: 100,
  },
)

const emit = defineEmits<{
  'update:modelValue': [value: string]
  submit: [value: string]
  selectSuggestion: [item: SuggestionItem]
  clear: []
}>()

const activeIndex = ref(-1)
const focused = ref(false)

const panelVisible = computed(
  () => focused.value && (props.suggestionLoading || props.suggestions.length > 0),
)

watch(
  () => props.suggestions,
  () => {
    activeIndex.value = -1
  },
)

function handleInput(value: string): void {
  emit('update:modelValue', value)
  activeIndex.value = -1
}

function handleFocus(): void {
  focused.value = true
}

/**
 * 失焦后稍作延迟再收起联想面板：先给联想项的 mousedown/click 留出触发时间（契约 §5.2）。
 */
function handleBlur(): void {
  window.setTimeout(() => {
    closePanel()
  }, 120)
}

function closePanel(): void {
  focused.value = false
  activeIndex.value = -1
}

function moveActive(step: number): void {
  const total = props.suggestions.length
  if (!total) return
  focused.value = true
  const next = activeIndex.value + step
  activeIndex.value = next < 0 ? total - 1 : next >= total ? 0 : next
}

function handleSubmit(): void {
  const word = props.modelValue.trim()
  if (!word) {
    emit('clear')
    return
  }
  closePanel()
  emit('submit', word)
}

function handleEnter(): void {
  const current = props.suggestions[activeIndex.value]
  if (activeIndex.value >= 0 && current) {
    handleSelect(current)
    return
  }
  handleSubmit()
}

function handleSelect(item: SuggestionItem): void {
  emit('update:modelValue', item.text)
  closePanel()
  emit('selectSuggestion', item)
}

function handleClear(): void {
  emit('update:modelValue', '')
  emit('clear')
}
</script>

<style scoped>
.search-box {
  position: relative;
  width: 100%;
}

.search-box__field {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
}

.search-box__field :deep(.el-input__inner) {
  height: 44px;
  font-size: var(--app-font-size-md);
}

.search-box__field :deep(.el-input__wrapper) {
  border-radius: var(--app-radius-md);
  box-shadow: 0 0 0 1px var(--app-color-border) inset;
}

.search-box__field :deep(.el-input__wrapper.is-focus) {
  box-shadow: var(--app-focus-ring);
}

.search-box__submit {
  min-width: 88px;
  height: 44px;
  border-radius: var(--app-radius-md);
}

@media (max-width: 640px) {
  .search-box__field {
    flex-direction: column;
    align-items: stretch;
  }

  .search-box__submit {
    width: 100%;
  }
}
</style>
