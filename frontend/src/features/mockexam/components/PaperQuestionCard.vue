<template>
  <article class="paper-question">
    <header class="paper-question__head">
      <span class="paper-question__seq">{{ question.seq }}.</span>
      <span class="paper-question__type">{{ typeLabel }}</span>
      <span class="paper-question__score">{{ question.score }} 分</span>
    </header>

    <p class="paper-question__stem">{{ question.stem }}</p>

    <!-- 单选 / 判断：字符串答案；多选：逗号分隔 -->
    <el-checkbox-group
      v-if="question.type === 'MULTIPLE_CHOICE'"
      :model-value="selectedList"
      :disabled="readonly"
      class="paper-question__options"
      @update:model-value="handleMultiChange"
    >
      <el-checkbox v-for="item in optionList" :key="item.key" :value="item.key" :label="item.key">
        {{ item.key }}. {{ item.text }}
      </el-checkbox>
    </el-checkbox-group>

    <el-radio-group
      v-else
      :model-value="modelValue"
      :disabled="readonly"
      class="paper-question__options"
      @update:model-value="handleSingleChange"
    >
      <el-radio v-for="item in optionList" :key="item.key" :value="item.key" :label="item.key">
        {{ item.key }}. {{ item.text }}
      </el-radio>
    </el-radio-group>
  </article>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { PaperQuestion, QuestionType } from '../types'

const props = withDefaults(
  defineProps<{
    question: PaperQuestion
    modelValue: string
    readonly?: boolean
  }>(),
  { readonly: false },
)

const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

const TYPE_LABELS: Record<QuestionType, string> = {
  SINGLE_CHOICE: '单选题',
  MULTIPLE_CHOICE: '多选题',
  TRUE_FALSE: '判断题',
  SHORT_ANSWER: '简答题',
  CALCULATION: '计算题',
  PROOF: '证明题',
}

const typeLabel = computed(() => TYPE_LABELS[props.question.type] ?? props.question.type)

/** 判断题没有 options 时给「正确 / 错误」两个固定选项 */
const optionList = computed<{ key: string; text: string }[]>(() => {
  const entries = Object.entries(props.question.options ?? {})
  if (entries.length > 0) {
    return entries
      .map(([key, text]) => ({ key, text: String(text) }))
      .sort((a, b) => a.key.localeCompare(b.key))
  }
  if (props.question.type === 'TRUE_FALSE') {
    return [
      { key: 'TRUE', text: '正确' },
      { key: 'FALSE', text: '错误' },
    ]
  }
  return []
})

const selectedList = computed<string[]>(() =>
  props.modelValue
    ? props.modelValue
        .split(',')
        .map((part) => part.trim())
        .filter((part) => part !== '')
    : [],
)

function handleSingleChange(value: string | number | boolean): void {
  emit('update:modelValue', String(value))
}

/** 多选按选项顺序拼接，和后端 normalizeMulti 的集合比较口径一致 */
function handleMultiChange(value: (string | number | boolean)[]): void {
  const keys = value.map((item) => String(item))
  const ordered = optionList.value
    .map((item) => item.key)
    .filter((key) => keys.includes(key))
  emit('update:modelValue', ordered.join(','))
}
</script>

<style scoped>
.paper-question {
  padding: var(--app-space-4) 0;
  border-bottom: 1px solid var(--app-color-border);
}
.paper-question__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--app-color-text-muted);
}
.paper-question__seq {
  font-weight: 600;
  color: var(--app-color-text);
}
.paper-question__stem {
  margin: 0 0 12px;
  line-height: 1.7;
}
.paper-question__options {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
</style>