<script setup lang="ts">
/** 新建 / 编辑知识库对话框（成员 C 文档 §7：默认“考研数学一 / 数学一 / 公开”） */
import { reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { ApiError } from '../../../../shared/api/request'
import { createKnowledgeBase, updateKnowledgeBase } from '../api/knowledgeAdmin.api'
import { SUBJECT_OPTIONS } from '../lib/status'
import type { KnowledgeBase } from '../types'

const props = defineProps<{
  modelValue: boolean
  /** null = 新建 */
  knowledgeBase: KnowledgeBase | null
}>()

const emit = defineEmits<{
  (event: 'update:modelValue', value: boolean): void
  (event: 'saved', base: KnowledgeBase): void
}>()

const formRef = ref<FormInstance>()
const saving = ref(false)

const form = reactive({
  name: '考研数学一',
  subject: '数学一',
  description: '',
  visibility: 1,
})

const rules: FormRules = {
  name: [
    { required: true, message: '知识库名称必填', trigger: 'blur' },
    { max: 64, message: '名称不超过 64 个字符', trigger: 'blur' },
  ],
  subject: [{ required: true, message: '请选择科目', trigger: 'change' }],
}

const isEdit = ref(false)

watch(
  () => props.modelValue,
  (visible) => {
    if (!visible) return
    isEdit.value = props.knowledgeBase !== null
    form.name = props.knowledgeBase?.name ?? '考研数学一'
    form.subject = props.knowledgeBase?.subject ?? '数学一'
    form.description = props.knowledgeBase?.description ?? ''
    form.visibility = props.knowledgeBase?.visibility ?? 1
    formRef.value?.clearValidate()
  },
)

async function handleSubmit(): Promise<void> {
  if (saving.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    const payload = {
      name: form.name.trim(),
      subject: form.subject,
      description: form.description.trim(),
      visibility: form.visibility,
    }
    const saved = props.knowledgeBase
      ? await updateKnowledgeBase(props.knowledgeBase.id, payload)
      : await createKnowledgeBase(payload)
    ElMessage.success(props.knowledgeBase ? '知识库已更新' : '知识库已创建')
    emit('saved', saved)
    emit('update:modelValue', false)
  } catch (error) {
    // 同名等业务错误：保留表单内容，允许用户改名后重试
    ElMessage.error(error instanceof ApiError ? error.message : '保存失败，请稍后重试')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    :title="isEdit ? '编辑知识库' : '新建知识库'"
    width="460px"
    destroy-on-close
    @update:model-value="(value: boolean) => emit('update:modelValue', value)"
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="72px" @submit.prevent>
      <el-form-item label="名称" prop="name">
        <el-input v-model="form.name" maxlength="64" show-word-limit placeholder="如：考研数学一" />
      </el-form-item>
      <el-form-item label="科目" prop="subject">
        <el-select v-model="form.subject" class="kb-dialog__full">
          <el-option
            v-for="option in SUBJECT_OPTIONS"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="描述">
        <el-input
          v-model="form.description"
          type="textarea"
          :rows="3"
          maxlength="500"
          show-word-limit
          placeholder="用途、维护人、适用年份等"
        />
      </el-form-item>
      <el-form-item label="可见性">
        <el-radio-group v-model="form.visibility">
          <el-radio :value="1">公开</el-radio>
          <el-radio :value="0">私有</el-radio>
        </el-radio-group>
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="saving" @click="handleSubmit">
        {{ isEdit ? '保存' : '创建' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.kb-dialog__full {
  width: 100%;
}
</style>
