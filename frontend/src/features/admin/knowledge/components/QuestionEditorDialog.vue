<script setup lang="ts">
/** 题目新增/编辑弹窗（成员 C 文档 §12.1） */
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError } from '../../../../shared/api/request'
import { createQuestion, updateQuestion } from '../api/knowledgeAdmin.api'
import { DIFFICULTY_OPTIONS, QUESTION_TYPE_OPTIONS } from '../lib/status'
import { requiresOptions, validateQuestionDraft } from '../lib/questionRules'
import type { KnowledgePoint, Question, QuestionType } from '../types'

const props = defineProps<{
  modelValue: boolean
  question: Question | null
  subject: string
  pointOptions: KnowledgePoint[]
  readonly?: boolean
}>()

const emit = defineEmits<{
  (event: 'update:modelValue', value: boolean): void
  (event: 'saved'): void
}>()

const saving = ref(false)
const optionKeys = ['A', 'B', 'C', 'D']

const form = reactive({
  questionCode: '',
  subject: '数学一',
  type: 'SINGLE_CHOICE' as QuestionType,
  difficulty: 'MEDIUM' as Question['difficulty'],
  stem: '',
  answer: '',
  explanation: '',
  primaryPointId: null as number | null,
  relatedPointIds: [] as number[],
  sourceName: '',
})
const options = reactive<Record<string, string>>({ A: '', B: '', C: '', D: '' })

const isChoice = computed(() => requiresOptions(form.type))

watch(
  () => props.modelValue,
  (visible) => {
    if (!visible) return
    const question = props.question
    form.questionCode = question?.questionCode ?? ''
    form.subject = question?.subject ?? props.subject
    form.type = question?.type ?? 'SINGLE_CHOICE'
    form.difficulty = question?.difficulty ?? 'MEDIUM'
    form.stem = question?.stem ?? ''
    form.answer = question?.answer ?? ''
    form.explanation = question?.explanation ?? ''
    form.sourceName = question?.sourceName ?? ''
    const primary = question?.knowledgePoints.find((point) => point.relationType === 'PRIMARY')
    const related = question?.knowledgePoints.filter((point) => point.relationType !== 'PRIMARY') ?? []
    form.primaryPointId = primary?.id ?? question?.knowledgePoints[0]?.id ?? null
    form.relatedPointIds = related.map((point) => point.id)
    optionKeys.forEach((key) => {
      options[key] = question?.options?.[key] ?? ''
    })
  },
)

async function handleSave(): Promise<void> {
  if (saving.value) return
  const payload = {
    questionCode: form.questionCode.trim(),
    subject: form.subject,
    type: form.type,
    difficulty: form.difficulty,
    stem: form.stem.trim(),
    options: isChoice.value
      ? optionKeys.reduce<Record<string, string>>((acc, key) => {
          if (options[key].trim()) acc[key] = options[key].trim()
          return acc
        }, {})
      : null,
    answer: form.answer.trim(),
    explanation: form.explanation.trim(),
    knowledgePoints: [
      ...(form.primaryPointId
        ? [{ id: form.primaryPointId, relationType: 'PRIMARY' as const }]
        : []),
      ...form.relatedPointIds.map((id) => ({ id, relationType: 'RELATED' as const })),
    ],
    sourceName: form.sourceName.trim(),
  }

  const errorMessage = validateQuestionDraft({
    questionCode: payload.questionCode,
    stem: payload.stem,
    type: payload.type,
    answer: payload.answer,
    options: payload.options,
    knowledgePoints: payload.knowledgePoints,
  })
  if (errorMessage) {
    ElMessage.warning(errorMessage)
    return
  }

  saving.value = true
  try {
    if (props.question) {
      await updateQuestion(props.question.id, payload)
      ElMessage.success('题目已更新')
    } else {
      await createQuestion(payload)
      ElMessage.success('题目已创建（草稿状态，需审核后发布）')
    }
    emit('saved')
    emit('update:modelValue', false)
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '保存失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    :title="readonly ? '查看题目' : question ? '编辑题目' : '新增题目'"
    width="680px"
    destroy-on-close
    @update:model-value="(value: boolean) => emit('update:modelValue', value)"
  >
    <el-form label-width="88px" class="question-editor" :disabled="readonly">
      <el-form-item label="题目编号" required>
        <el-input v-model="form.questionCode" maxlength="64" placeholder="Q_MATH1_CALC_007_001" />
      </el-form-item>
      <el-form-item label="科目">
        <el-input v-model="form.subject" maxlength="32" />
      </el-form-item>
      <el-form-item label="题型">
        <el-select v-model="form.type" class="question-editor__full">
          <el-option v-for="option in QUESTION_TYPE_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="难度">
        <el-select v-model="form.difficulty" class="question-editor__full">
          <el-option v-for="option in DIFFICULTY_OPTIONS" :key="option.value" :label="option.label" :value="option.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="题干" required>
        <el-input v-model="form.stem" type="textarea" :rows="3" maxlength="2000" show-word-limit />
      </el-form-item>

      <template v-if="isChoice">
        <el-form-item v-for="key in optionKeys" :key="key" :label="`选项 ${key}`">
          <el-input v-model="options[key]" maxlength="500" />
        </el-form-item>
      </template>

      <el-form-item label="答案" required>
        <el-input v-model="form.answer" maxlength="500" placeholder="单选填 B，多选填 B,D" />
      </el-form-item>
      <el-form-item label="解析">
        <el-input v-model="form.explanation" type="textarea" :rows="2" maxlength="2000" />
      </el-form-item>
      <el-form-item label="主知识点" required>
        <el-select v-model="form.primaryPointId" filterable class="question-editor__full" placeholder="推荐默认绑定主知识点">
          <el-option
            v-for="point in pointOptions"
            :key="point.id"
            :label="`${point.name}（${point.code}）`"
            :value="point.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="关联知识点">
        <el-select v-model="form.relatedPointIds" multiple filterable collapse-tags class="question-editor__full">
          <el-option
            v-for="point in pointOptions"
            :key="point.id"
            :label="`${point.name}（${point.code}）`"
            :value="point.id"
            :disabled="point.id === form.primaryPointId"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="来源">
        <el-input v-model="form.sourceName" maxlength="255" placeholder="如：团队整理 / 某年真题" />
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button @click="emit('update:modelValue', false)">关闭</el-button>
      <el-button v-if="!readonly" type="primary" :loading="saving" @click="handleSave">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.question-editor__full {
  width: 100%;
}
</style>
