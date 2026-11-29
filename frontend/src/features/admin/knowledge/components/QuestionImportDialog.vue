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

const TEMPLATE = `# 每行一条：题干|选项JSON|知识点稳定ID
拉格朗日中值定理的条件是什么？|{"A":"闭区间连续","B":"开区间可导"}|KP_MATH1_CALC_007`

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
    ElMessage.success(`导入完成：成功 ${imported.successCount} 条，失败 ${imported.failedCount} 条`)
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
      支持 YAML / JSON / 按行文本；导入按条返回结果，失败的条目会给出原因。
      <el-button link type="primary" @click="fillTemplate">填入模板</el-button>
    </p>
    <el-input v-model="text" type="textarea" :rows="10" placeholder="粘贴 YAML / JSON 或按行文本" />
    <div v-if="result" class="question-import__result">
      <p>
        成功 {{ result.successCount }} 条，跳过 {{ result.skippedCount }} 条，失败
        {{ result.failedCount }} 条
      </p>
      <ul v-if="result.failures.length">
        <li v-for="failure in result.failures" :key="failure.line">
          第 {{ failure.line }} 行：{{ failure.reason }}
        </li>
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
  color: #6d7d76;
}

.question-import__result {
  margin-top: 10px;
  font-size: 12px;
  color: #4a5b53;
}

.question-import__result ul {
  margin: 6px 0 0;
  padding-left: 18px;
  color: #b07c72;
}
</style>
