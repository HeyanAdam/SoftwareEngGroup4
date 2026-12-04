<script setup lang="ts">
/**
 * 检索测试（成员 C 文档 §14）
 * 「服务错误」与「零命中」必须分开：前者显示错误原因 + 重试，后者提示补资料/调知识点。
 */
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError } from '../../../../shared/api/request'
import { retrievalTest } from '../api/knowledgeAdmin.api'
import type { KnowledgePoint, RetrievalTestItem } from '../types'

const props = defineProps<{
  kbId: number | null
  subject: string
  pointOptions: KnowledgePoint[]
}>()

const form = reactive({
  query: '',
  topK: 5,
  knowledgePointIds: [] as number[],
})

const testing = ref(false)
const items = ref<RetrievalTestItem[]>([])
const serviceError = ref<string | null>(null)
const hasRun = ref(false)

async function runTest(): Promise<void> {
  if (testing.value) return
  if (!props.kbId) {
    ElMessage.warning('请先选择知识库')
    return
  }
  if (!form.query.trim()) {
    ElMessage.warning('请输入检索问题')
    return
  }
  testing.value = true
  serviceError.value = null
  try {
    const result = await retrievalTest(props.kbId, {
      query: form.query.trim(),
      topK: form.topK,
      subject: props.subject,
      knowledgePointIds: [...form.knowledgePointIds],
    })
    items.value = result.items
    hasRun.value = true
  } catch (error) {
    items.value = []
    hasRun.value = true
    serviceError.value = error instanceof ApiError ? error.message : '检索测试请求失败'
  } finally {
    testing.value = false
  }
}

function scorePercent(score: number): number {
  return Math.max(0, Math.min(100, Math.round(score * 100)))
}
</script>

<template>
  <div class="retrieval">
    <div class="retrieval__form">
      <el-input
        v-model="form.query"
        type="textarea"
        :rows="2"
        maxlength="200"
        show-word-limit
        placeholder="如：高数中值定理怎么用"
      />
      <div class="retrieval__row">
        <el-select v-model="form.topK" class="retrieval__topk" size="small">
          <el-option v-for="value in [3, 5, 10]" :key="value" :label="`TopK ${value}`" :value="value" />
        </el-select>
        <el-select
          v-model="form.knowledgePointIds"
          multiple
          filterable
          collapse-tags
          size="small"
          clearable
          class="retrieval__points"
          placeholder="限定知识点（可空）"
        >
          <el-option v-for="point in pointOptions" :key="point.id" :label="point.name" :value="point.id" />
        </el-select>
        <el-button type="primary" size="small" :loading="testing" @click="runTest">测试检索</el-button>
      </div>
      <p class="retrieval__tip">相似度阈值使用服务端默认，页面上不额外造假参数。</p>
    </div>

    <el-alert
      v-if="serviceError"
      class="retrieval__alert"
      type="error"
      :closable="false"
      show-icon
      :title="serviceError"
    >
      <el-button size="small" @click="runTest">重试</el-button>
    </el-alert>

    <div v-else-if="hasRun && !items.length" class="retrieval__zero">
      <p>没有达到阈值的切片</p>
      <p class="retrieval__zero-tip">请补充资料、调整知识点或检查切片质量</p>
    </div>

    <div v-else-if="items.length" class="retrieval__list">
      <el-card v-for="item in items" :key="item.chunkId" shadow="never" class="retrieval__card">
        <div class="retrieval__card-head">
          <div class="retrieval__card-title">
            <span class="retrieval__kp">{{ item.knowledgePointName || '未绑定知识点' }}</span>
            <span class="retrieval__kp-id">
              {{ item.knowledgePointId ? `KP ID ${item.knowledgePointId}` : '—' }}
            </span>
          </div>
          <el-tag size="small" type="success" disable-transitions>相似度 {{ scorePercent(item.score) }}%</el-tag>
        </div>
        <p class="retrieval__doc">
          {{ item.documentName }}
          <span v-if="item.pageNo !== null">· 第 {{ item.pageNo }} 页</span>
        </p>
        <p class="retrieval__snippet">{{ item.snippet }}</p>
      </el-card>
    </div>

    <el-empty v-else description="输入问题后点击「测试检索」" :image-size="70" />
  </div>
</template>

<style scoped>
.retrieval__form {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.retrieval__row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.retrieval__topk {
  width: 120px;
}

.retrieval__points {
  flex: 1 1 220px;
  min-width: 0;
}

.retrieval__tip {
  margin: 0;
  font-size: 12px;
  color: var(--app-color-text-muted);
}

.retrieval__alert {
  margin-top: 12px;
}

.retrieval__zero {
  margin-top: 18px;
  padding: 24px 0;
  text-align: center;
  border: 1px dashed var(--el-border-color);
  border-radius: 6px;
}

.retrieval__zero p {
  margin: 0;
  font-size: 13px;
  color: var(--app-color-text-secondary);
}

.retrieval__zero-tip {
  margin-top: 6px !important;
  font-size: 12px !important;
  color: var(--app-color-text-muted) !important;
}

.retrieval__list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 14px;
}

.retrieval__card {
  border: 1px solid var(--el-border-color-lighter);
}

.retrieval__card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.retrieval__card-title {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
  flex-wrap: wrap;
}

.retrieval__kp {
  font-size: 14px;
  font-weight: 600;
  color: #1f2b26;
}

.retrieval__kp-id {
  font-size: 11px;
  color: var(--app-color-text-muted);
}

.retrieval__doc {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--app-color-text-secondary);
  word-break: break-all;
}

.retrieval__snippet {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.7;
  color: #4a5b53;
  word-break: break-word;
}
</style>
