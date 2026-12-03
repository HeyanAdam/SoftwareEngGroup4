<template>
  <div class="app-search-input">
    <el-input
      :model-value="innerValue"
      :placeholder="placeholder"
      :clearable="clearable"
      :maxlength="maxlength"
      :disabled="disabled"
      :aria-label="placeholder"
      @update:model-value="handleInput"
      @keyup.enter="handleSubmit"
      @clear="handleClear"
    />
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'

const props = withDefaults(
  defineProps<{
    modelValue: string
    placeholder?: string
    clearable?: boolean
    maxlength?: number
    /** 输入防抖毫秒数，0 表示每次输入立即触发 */
    debounce?: number
    disabled?: boolean
  }>(),
  { placeholder: '搜索', clearable: true, maxlength: 50, debounce: 300, disabled: false },
)

const emit = defineEmits<{
  'update:modelValue': [value: string]
  search: [value: string]
  clear: []
}>()

const innerValue = ref(props.modelValue)
let timer: ReturnType<typeof setTimeout> | null = null

watch(
  () => props.modelValue,
  (value) => {
    if (value !== innerValue.value) innerValue.value = value
  },
)

function stopTimer() {
  if (timer) {
    clearTimeout(timer)
    timer = null
  }
}

function handleInput(value: string) {
  innerValue.value = value
  emit('update:modelValue', value)
  stopTimer()
  if (props.debounce > 0) {
    timer = setTimeout(() => emit('search', innerValue.value), props.debounce)
  } else {
    emit('search', value)
  }
}

function handleSubmit() {
  stopTimer()
  emit('search', innerValue.value)
}

function handleClear() {
  stopTimer()
  innerValue.value = ''
  emit('update:modelValue', '')
  emit('clear')
  emit('search', '')
}

onBeforeUnmount(stopTimer)
</script>

<style scoped>
.app-search-input {
  width: 100%;
  max-width: 320px;
}

@media (max-width: 640px) {
  .app-search-input {
    max-width: none;
  }
}
</style>
