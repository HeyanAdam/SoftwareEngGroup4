<template>
  <el-drawer
    :model-value="modelValue"
    title="命中摘要"
    size="480px"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div v-if="item" class="detail">
      <div class="detail__head">
        <AppStatusTag :type="item.resultType === 'QUESTION' ? 'warning' : 'info'">
          {{ label }}
        </AppStatusTag>
        <HighlightText tag="h2" class="detail__title" :html="item.titleHighlight || item.title" />
      </div>

      <SearchSnippet class="detail__snippet" :source="item.snippet" />

      <dl class="detail__meta">
        <div>
          <dt>科目</dt>
          <dd>{{ item.subjectName }}</dd>
        </div>
        <div v-if="item.knowledgePointNames.length">
          <dt>知识点（点击可筛选）</dt>
          <dd class="detail__points">
            <button
              v-for="(point, index) in item.knowledgePointNames"
              :key="point"
              type="button"
              class="detail__point"
              @click="emit('selectKnowledgePoint', item.knowledgePointIds?.[index] ?? null, point)"
            >
              {{ point }}
            </button>
          </dd>
        </div>
        <div v-if="item.pageNo">
          <dt>页码</dt>
          <dd>第 {{ item.pageNo }} 页</dd>
        </div>
        <div v-if="item.difficulty">
          <dt>难度</dt>
          <dd>{{ difficultyText }}</dd>
        </div>
        <div v-if="item.updatedAt">
          <dt>更新时间</dt>
          <dd>{{ item.updatedAt }}</dd>
        </div>
      </dl>

      <p class="detail__notice">
        这里展示的是命中片段与元数据；原资料正文请在知识库页面查看。
      </p>

      <p v-if="item.resultType === 'QUESTION'" class="detail__notice">
        搜索结果只返回题干，不含答案与解析；开始练习后再作答。
      </p>

      <div class="detail__actions">
        <el-button type="primary" @click="emit('askAi', item)">
          {{ item.resultType === 'QUESTION' ? '去 AI 答疑' : '问 AI' }}
        </el-button>
      </div>
    </div>
  </el-drawer>
</template>

<script setup lang="ts">
// [精读] 所属任务：全文检索（结果详情抽屉）。
// [精读] 展示：命中片段（已清洗高亮）、科目/类型/更新时间/难度等元数据、可点击的知识点标签；底部主按钮“问 AI / 去 AI 答疑”emit askAi 给 SearchPage。
// [精读] 边界：抽屉不展示资料全文，只提示“原资料正文请在知识库页面查看”；也不直接跳做题页。
import { computed } from 'vue'
import AppStatusTag from '../../../shared/components/AppStatusTag.vue'
import HighlightText from './HighlightText.vue'
import SearchSnippet from './SearchSnippet.vue'
import {
  SEARCH_DIFFICULTY_LABELS,
  SEARCH_TYPE_LABELS,
  type SearchItem,
} from '../search.types'

/**
 * 命中摘要抽屉：只展示搜索返回的片段与元数据，不请求正文（契约 §5.4）。
 * 知识点可点，与结果卡共用同一个筛选闭环；题目不渲染答案与解析。
 */
const props = defineProps<{ modelValue: boolean; item: SearchItem | null }>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  askAi: [item: SearchItem]
  selectKnowledgePoint: [id: number | null, name: string]
}>()

const label = computed(() => (props.item ? SEARCH_TYPE_LABELS[props.item.resultType] : ''))
const difficultyText = computed(() => {
  const difficulty = props.item?.difficulty
  return difficulty ? SEARCH_DIFFICULTY_LABELS[difficulty] ?? difficulty : ''
})
</script>

<style scoped>
.detail {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.detail__head {
  display: flex;
  align-items: flex-start;
  gap: var(--app-space-2);
}

.detail__title {
  font-size: var(--app-font-size-lg);
  font-weight: 600;
  line-height: var(--app-line-height-tight);
  color: var(--app-color-text);
}

.detail__snippet {
  font-size: var(--app-font-size-sm);
  line-height: var(--app-line-height-base);
  color: var(--app-color-text-secondary);
}

.detail__meta {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: var(--app-space-2);
  margin: 0;
  padding: var(--app-space-3);
  border-radius: var(--app-radius-md);
  background: var(--app-color-surface-soft);
}

.detail__meta div {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.detail__meta dt {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.detail__meta dd {
  margin: 0;
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text);
}

.detail__points {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}

.detail__point {
  padding: 2px var(--app-space-2);
  border: none;
  border-radius: var(--app-radius-sm);
  background: var(--app-color-bg);
  color: var(--app-color-primary);
  font-size: var(--app-font-size-sm);
  cursor: pointer;
}

.detail__point:hover {
  background: var(--app-color-surface-soft);
}

.detail__notice {
  margin: 0;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.detail__actions :deep(.el-button) {
  min-height: 44px;
}
</style>
