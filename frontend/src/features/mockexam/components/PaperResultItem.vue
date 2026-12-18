<template>
  <article class="paper-result" :class="{ 'paper-result--wrong': isWrong }">
    <header class="paper-result__head">
      <span class="paper-result__seq">{{ question.seq }}.</span>
      <span>{{ question.stem }}</span>
      <el-tag size="small" :type="isWrong ? 'danger' : 'success'">
        {{ isWrong ? '答错' : '答对' }}
      </el-tag>
    </header>

    <dl class="paper-result__meta">
      <div>
        <dt>你的答案</dt>
        <dd>{{ displayAnswer(question.userAnswer) }}</dd>
      </div>
      <div>
        <dt>正确答案</dt>
        <dd>{{ displayAnswer(question.answer) }}</dd>
      </div>
      <div v-if="knowledgeNames">
        <dt>知识点</dt>
        <dd>{{ knowledgeNames }}</dd>
      </div>
    </dl>

    <p v-if="question.explanation" class="paper-result__explanation">
      <strong>解析：</strong>{{ question.explanation }}
    </p>
  </article>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { PaperQuestion } from '../types'

const props = defineProps<{ question: PaperQuestion }>()

const isWrong = computed(() => props.question.correct === 0)

const knowledgeNames = computed(() =>
  (props.question.knowledgePoints ?? [])
    .map((item) => item.name)
    .filter((name): name is string => Boolean(name))
    .join('、'),
)

/** 空答案按未作答展示，不伪装成答对或答错 */
function displayAnswer(value: string | null): string {
  return value && value.trim() !== '' ? value : '未作答'
}
</script>

<style scoped>
.paper-result {
  padding: var(--app-space-4) 0;
  border-bottom: 1px solid var(--app-color-border);
}
.paper-result__head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  line-height: 1.7;
}
.paper-result__seq {
  flex: none;
  font-weight: 600;
}
.paper-result__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 24px;
  margin: 8px 0;
  font-size: 13px;
}
.paper-result__meta div {
  display: flex;
  gap: 6px;
}
.paper-result__meta dt {
  color: var(--app-color-text-muted);
}
.paper-result__meta dd {
  margin: 0;
  font-weight: 600;
}
.paper-result--wrong .paper-result__meta dd {
  font-weight: 400;
}
.paper-result__explanation {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--app-color-text-muted);
}
</style>