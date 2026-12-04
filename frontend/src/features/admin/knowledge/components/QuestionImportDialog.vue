<script setup lang="ts">
/** 题目批量导入（成员 C 文档 §12.1）：YAML/JSON 文本粘贴，结果逐条显示 */
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError } from '../../../../shared/api/request'
import { importQuestions } from '../api/knowledgeAdmin.api'
import type { ImportResult } from '../types'

const props = defineProps<{ modelValue: boolean }>()

const emit = defineEmits<{
  (event: 'update:modelValue', value: boolean): void
  (event: 'imported'): void
}>()

const text = ref('')
const importing = ref(false)
const result = ref<ImportResult | null>(null)

const TEMPLATE = `[
  {
    "questionCode": "Q_MATH1_CALC_007_001",
    "subject": "数学一",
    "type": "SINGLE_CHOICE",
    "difficulty": "MEDIUM",
    "stem": "拉格朗日中值定理成立的条件是什么？",
    "options": { "A": "闭区间连续、开区间可导", "B": "只需区间端点连续" },
    "answer": "A",
    "explanation": "闭区间连续、开区间可导是定理成立的前提",
    "knowledgePoints": [{ "id": 1, "relationType": "PRIMARY" }]
  }
]`

watch(
  () => props.modelValue,
  (visible) => {
    if (!visible) return
    text.value = ''
    result.value = null
  },
)

async function handleImport(): Promise<void> {
  if (importing.value) return
  if (!text.value.trim()) {
    ElMessage.warning('请粘贴导入内容')
    return
  }
  importing.value = true
  try {
    const imported = await importQuestions(text.value)
    result.value = imported
    ElMessage.success(
      `导入完成：新增 ${imported.created}、更新 ${imported.updated}、跳过 ${imported.skipped}、失败 ${imported.errors.length}`,
    )
    emit('imported')
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '导入失败')
  } finally {
    importing.value = false
  }
}

function fillTemplate(): void {
  text.value = TEMPLATE
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    title="批量导入题目"
    width="600px"
    destroy-on-close
    @update:model-value="(value: boolean) => emit('update:modelValue', value)"
  >
    <p class="question-import__tip">
      后端接收裸文本：JSON 数组，或含 <code>items</code> 列表的 YAML；每条必须带
      <code>questionCode</code>，且 <code>stem</code>、<code>answer</code>、<code>explanation</code> 不能为空。
      <el-button link type="primary" @click="fillTemplate">填入模板</el-button>
    </p>
    <el-input v-model="text" type="textarea" :rows="10" placeholder="粘贴 JSON 数组或 YAML" />
    <div v-if="result" class="question-import__result">
      <p>
        新增 {{ result.created }} 条，更新 {{ result.updated }} 条，跳过 {{ result.skipped }} 条，失败
        {{ result.errors.length }} 条
      </p>
      <ul v-if="result.errors.length">
        <li v-for="(reason, index) in result.errors" :key="index">{{ reason }}</li>
      </ul>
    </div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">关闭</el-button>
      <el-button type="primary" :loading="importing" @click="handleImport">开始导入</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.question-import__tip {
  margin: 0 0 8px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--app-color-text-secondary);
}

.question-import__result {
  margin-top: 10px;
  font-size: 12px;
  color: #4a5b53;
}

.question-import__result ul {
  margin: 6px 0 0;
  padding-left: 18px;
  color: var(--app-color-danger);
}
</style>
