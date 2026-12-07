<template>
  <el-dialog
    v-model="visible"
    class="question-preview"
    width="520px"
    :close-on-click-modal="false"
    append-to-body
    data-test="question-preview-dialog"
    @closed="emit('closed')"
  >
    <template #header>
      <div class="question-preview__head">
        <div>
          <p class="question-preview__eyebrow">题目预览</p>
          <h3 class="question-preview__title">{{ item?.title || '巩固练习' }}</h3>
        </div>
        <div v-if="item?.question" class="question-preview__meta">
          <span>{{ questionTypeLabel(item.question.type) }}</span>
          <span>{{ difficultyLabel(item.question.difficulty) }}</span>
          <span>{{ minutes }} 分钟</span>
        </div>
      </div>
    </template>

    <div v-if="item?.question" class="question-preview__body">
      <p class="question-preview__point">{{ item.knowledgePoint?.name || '相关知识点' }}</p>
      <p class="question-preview__stem">{{ item.question.stemPreview }}</p>
      <div class="question-preview__reason">
        <span>为什么推荐</span>
        <p>{{ item.reason }}</p>
      </div>
      <p class="question-preview__hint">开始练习后会加载完整题干和选项，提交后才能看到答案与解析。</p>
    </div>

    <template #footer>
      <div class="question-preview__footer">
        <el-button size="small" @click="visible = false">稍后再说</el-button>
        <el-button type="primary" size="small" data-test="preview-start-practice" @click="startPractice">
          开始练习
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { ChatRecommendation } from '../recommendation.types'
import { difficultyLabel, questionTypeLabel } from '../chatCoach'

interface Props {
  modelValue: boolean
  item: ChatRecommendation | null
}

const props = defineProps<Props>()
const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  'start-practice': [item: ChatRecommendation]
  closed: []
}>()

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})
const minutes = computed(() => props.item?.question?.estimatedMinutes || props.item?.estimatedMinutes || 8)

function startPractice(): void {
  if (!props.item) return
  emit('start-practice', props.item)
  visible.value = false
}
</script>

<style scoped>
.question-preview__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding-right: 24px;
}

.question-preview__eyebrow {
  margin: 0 0 2px;
  font-size: 11px;
  color: var(--app-color-primary);
}

.question-preview__title {
  margin: 0;
  font-size: 17px;
  line-height: 1.4;
}

.question-preview__meta {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 6px;
  max-width: 46%;
}

.question-preview__meta span {
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 11px;
  line-height: 18px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  white-space: nowrap;
}

.question-preview__body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.question-preview__point {
  margin: 0;
  font-size: 11px;
  color: var(--app-color-primary);
}

.question-preview__stem {
  margin: 0;
  padding: 14px;
  border-radius: 12px;
  font-size: 15px;
  line-height: 1.75;
  color: var(--el-text-color-primary);
  background: linear-gradient(135deg, #eff8e8, #fbfef7);
  white-space: pre-wrap;
}

.question-preview__reason {
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--el-fill-color-lighter);
}

.question-preview__reason span {
  font-size: 11px;
  color: var(--el-text-color-secondary);
}

.question-preview__reason p {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.65;
  color: var(--el-text-color-regular);
}

.question-preview__hint {
  margin: 0;
  font-size: 11px;
  line-height: 1.6;
  color: var(--el-text-color-placeholder);
}

.question-preview__footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

@media (max-width: 600px) {
  .question-preview__head {
    flex-direction: column;
  }

  .question-preview__meta {
    justify-content: flex-start;
    max-width: 100%;
  }

  .question-preview__footer :deep(.el-button) {
    flex: 1;
  }
}
</style>
