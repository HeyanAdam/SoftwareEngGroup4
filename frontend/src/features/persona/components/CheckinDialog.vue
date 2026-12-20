<template>
  <el-dialog
    :model-value="modelValue"
    title="今日打卡"
    width="420px"
    :close-on-click-modal="false"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <el-form label-position="top" @submit.prevent>
      <el-form-item label="今天的状态">
        <el-radio-group v-model="mood" :disabled="submitting">
          <el-radio-button v-for="item in MOOD_OPTIONS" :key="item.value" :value="item.value">
            {{ item.label }}
          </el-radio-button>
        </el-radio-group>
      </el-form-item>

      <p v-if="mood === 'low'" class="dialog__low">
        {{ LOW_MOOD_TIP }}
        <el-button link type="primary" size="small" @click="emit('chat')">我想和 AI 聊聊</el-button>
      </p>

      <el-form-item label="学习分钟（可留空）">
        <el-input-number
          v-model="studyMinutes"
          :min="0"
          :max="1440"
          :step="5"
          :disabled="submitting"
          controls-position="right"
        />
      </el-form-item>

      <el-form-item :label="`备注（选填，最多 ${CHECKIN_NOTE_LIMIT} 字）`">
        <el-input
          v-model="note"
          type="textarea"
          :rows="2"
          :maxlength="CHECKIN_NOTE_LIMIT"
          show-word-limit
          :disabled="submitting"
          placeholder="今天学了什么，或者卡在哪了"
        />
      </el-form-item>

      <el-alert
        v-if="error"
        :title="error"
        type="error"
        show-icon
        :closable="false"
        class="dialog__error"
      />
    </el-form>

    <template #footer>
      <el-button :disabled="submitting" @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="handleSubmit">提交打卡</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
// [精读] 所属任务：AI 数字人（打卡弹窗）。
// [精读] 文件定位：表单只管收集 mood / studyMinutes / note 并 emit('submit', CheckinPayload)；submitting、error 全由父组件传入，组件不自己调接口、不自己关弹窗。
// [精读] 答辩要点：每次打开（watch modelValue 变 true）重置三个字段并把学习分钟预填为 defaultMinutes（父组件传 overview.estimatedStudyMinutes）；提交时 studyMinutes>0 才带，note trim 后非空才带；error 有值时弹窗保持打开、输入保留。
// [精读] 易混：mood==='low' 时只显示 LOW_MOOD_TIP 与“我想和 AI 聊聊”按钮（emit('chat') 由页面带 LOW_MOOD_CHAT_PROMPT 跳 /chat），前端不做任何心理危机判定；Mood 小写，发请求前由 persona.api buildCheckinBody 转大写。
import { ref, watch } from 'vue'
import { CHECKIN_NOTE_LIMIT, LOW_MOOD_TIP, MOOD_OPTIONS } from '../lib/persona.copy'
import type { CheckinMood, CheckinPayload } from '../types'

/**
 * 打卡弹窗
 *
 * 失败时弹窗不关闭、输入不清空 —— 用户刚写完备注，不能因为一次 500 就白写。
 * 所以 submitting / error 都由父组件传进来，提交只 emit，不改自己的状态。
 */
interface Props {
  modelValue: boolean
  submitting?: boolean
  error?: string
  /** 默认学习分钟：今日已完成任务的预计时长 */
  defaultMinutes?: number
}

const props = withDefaults(defineProps<Props>(), {
  submitting: false,
  error: '',
  defaultMinutes: 0,
})

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  submit: [payload: CheckinPayload]
  chat: []
}>()

const mood = ref<CheckinMood>('good')
const studyMinutes = ref<number>(props.defaultMinutes)
const note = ref('')

// 每次打开重置为服务端给的默认值，避免带着上一次的备注提交
watch(
  () => props.modelValue,
  (visible) => {
    if (!visible) return
    mood.value = 'good'
    studyMinutes.value = props.defaultMinutes
    note.value = ''
  },
)

// [精读] 只组装必填 mood，可选字段为空就不传（让后端按缺省逻辑处理 studyMinutes，而不是传 0 覆盖）。
function handleSubmit(): void {
  const payload: CheckinPayload = { mood: mood.value }
  if (studyMinutes.value > 0) payload.studyMinutes = studyMinutes.value
  if (note.value.trim()) payload.note = note.value.trim()
  emit('submit', payload)
}
</script>

<style scoped>
.dialog__low {
  margin: -4px 0 12px;
  padding: 8px 10px;
  border-radius: 6px;
  background: var(--el-color-warning-light-9);
  font-size: 12px;
  color: var(--el-color-warning-dark-2);
}

.dialog__error {
  margin-top: 4px;
}
</style>