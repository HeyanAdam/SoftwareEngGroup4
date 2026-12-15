<script setup lang="ts">
/**
 * 知识点标签页（成员 C 文档 §12）
 * 树形展示 + 稳定 ID + 文档/题目计数 + 覆盖状态；被引用的节点默认禁止删除。
 */
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError } from '../../../../shared/api/request'
import {
  createKnowledgePoint,
  importKnowledgePoints,
  listKnowledgePoints,
  updateKnowledgePoint,
} from '../api/knowledgeAdmin.api'
import {
  COVERAGE_LABEL,
  COVERAGE_TONE,
  DIFFICULTY_LABEL,
  resolveCoverage,
} from '../lib/status'
import { isValidKnowledgePointCode } from '../lib/tree'
import type { ImportResult, KnowledgePoint } from '../types'

const props = defineProps<{
  subject: string
  canCreate: boolean
}>()

const emit = defineEmits<{
  (event: 'updated', tree: KnowledgePoint[]): void
}>()

const tree = ref<KnowledgePoint[]>([])
const loading = ref(false)
const error = ref<string | null>(null)

const editVisible = ref(false)
const editTarget = ref<KnowledgePoint | null>(null)
const saving = ref(false)
const form = reactive({
  code: '',
  name: '',
  parentId: null as number | null,
  aliases: [] as string[],
  description: '',
  difficulty: 'MEDIUM' as KnowledgePoint['difficulty'],
  sort: 10,
})

const importVisible = ref(false)
const importText = ref('')
const importing = ref(false)
const importResult = ref<ImportResult | null>(null)

/** 父节点下拉：整棵树拉平，含当前选中的父级 */
const nodeOptions = computed(() => {
  const walk = (nodes: KnowledgePoint[], depth = 0): Array<{ id: number; label: string }> =>
    nodes.flatMap((node) => [
      {
        id: node.id,
        label: `${'　'.repeat(depth)}${node.name}（${node.code}）`,
      },
      ...walk(node.children ?? [], depth + 1),
    ])
  return walk(tree.value)
})

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    tree.value = await listKnowledgePoints({ subject: props.subject, tree: true })
    emit('updated', tree.value)
  } catch (err) {
    tree.value = []
    error.value = err instanceof ApiError ? err.message : '知识点加载失败'
  } finally {
    loading.value = false
  }
}

watch(() => props.subject, () => void load())
onMounted(() => void load())

function coverageOf(node: KnowledgePoint): string {
  const coverage = resolveCoverage(node.documentCount, node.questionCount)
  return coverage ? COVERAGE_LABEL[coverage] : '未知'
}

function coverageTone(node: KnowledgePoint): 'info' | 'warning' | 'success' | 'danger' {
  const coverage = resolveCoverage(node.documentCount, node.questionCount)
  return coverage ? COVERAGE_TONE[coverage] : 'info'
}

/** 树节点数据在模板里是 any，这里收口成窄类型，避免模板里直接索引 */
function difficultyLabel(value: string | null): string {
  if (!value) return ''
  return DIFFICULTY_LABEL[value as keyof typeof DIFFICULTY_LABEL] ?? value
}

function openCreate(parent: KnowledgePoint | null): void {
  editTarget.value = null
  form.code = ''
  form.name = ''
  form.parentId = parent?.id ?? null
  form.aliases = []
  form.description = ''
  form.difficulty = 'MEDIUM'
  form.sort = 10
  editVisible.value = true
}

function openEdit(node: KnowledgePoint): void {
  editTarget.value = node
  form.code = node.code
  form.name = node.name
  form.parentId = node.parentId
  form.aliases = [...(node.aliases ?? [])]
  form.description = node.description ?? ''
  form.difficulty = node.difficulty
  form.sort = node.sort
  editVisible.value = true
}

async function handleSave(): Promise<void> {
  if (saving.value) return
  if (!form.name.trim()) {
    ElMessage.warning('知识点名称必填')
    return
  }
  if (!editTarget.value && !isValidKnowledgePointCode(form.code.trim())) {
    ElMessage.warning('稳定 ID 需为 KP_MATH1_<CALC|LINALG|PROB>_<3位>，其它科目用 KP_<科目>_<模块>_<3位>')
    return
  }
  saving.value = true
  try {
    if (editTarget.value) {
      // 契约 §6.1：ID 创建后不可修改，编辑只提交名称/别名/描述/难度/排序/父节点
      await updateKnowledgePoint(editTarget.value.id, {
        name: form.name.trim(),
        aliases: [...form.aliases],
        description: form.description.trim(),
        difficulty: form.difficulty,
        parentId: form.parentId,
        sort: form.sort,
      })
      ElMessage.success('知识点已更新')
    } else {
      await createKnowledgePoint({
        code: form.code.trim(),
        subject: props.subject,
        parentId: form.parentId,
        name: form.name.trim(),
        aliases: [...form.aliases],
        description: form.description.trim(),
        difficulty: form.difficulty,
        sort: form.sort,
      })
      ElMessage.success('知识点已创建')
    }
    editVisible.value = false
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function handleRemove(node: KnowledgePoint): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认停用知识点“${node.name}”（${node.code}）？契约未提供删除接口，只能置为停用（status=0）；后端未返回该知识点的文档/题目引用数，停用前请自行确认引用情况。`,
      '停用知识点',
      { type: 'warning', confirmButtonText: '停用', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await updateKnowledgePoint(node.id, { status: 0 })
    ElMessage.success('知识点已停用')
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '停用失败')
  }
}

function openImport(): void {
  importText.value = ''
  importResult.value = null
  importVisible.value = true
}

async function handleImport(): Promise<void> {
  if (importing.value) return
  if (!importText.value.trim()) {
    ElMessage.warning('请粘贴 YAML 或 CSV 文本')
    return
  }
  importing.value = true
  try {
    const result = await importKnowledgePoints(importText.value)
    importResult.value = result
    ElMessage.success(
      `导入完成：新增 ${result.created}、更新 ${result.updated}、跳过 ${result.skipped}、失败 ${result.errors.length}`,
    )
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '导入失败')
  } finally {
    importing.value = false
  }
}
</script>

<template>
  <div class="kp-tree">
    <div class="kp-tree__toolbar">
      <el-button size="small" @click="load" :loading="loading">刷新</el-button>
      <el-button v-if="canCreate" size="small" type="primary" @click="openCreate(null)">
        新增知识点
      </el-button>
      <el-button v-if="canCreate" size="small" @click="openImport">导入知识点</el-button>
    </div>

    <el-alert
      class="kp-tree__alert"
      type="info"
      :closable="false"
      show-icon
      title="后端知识点接口未返回文档数/题目数，覆盖状态（无资料 / 有资料无题 / 完整）暂时无法计算，按「未知」处理。"
    />

    <el-alert
      v-if="error"
      class="kp-tree__alert"
      type="error"
      :closable="false"
      show-icon
      :title="error"
    >
      <el-button size="small" @click="load">重试</el-button>
    </el-alert>

    <div v-loading="loading" class="kp-tree__body">
      <el-empty v-if="!loading && !tree.length" description="还没有知识点，先新增或导入一份知识点表">
        <el-button v-if="canCreate" size="small" type="primary" @click="openCreate(null)">
          新增知识点
        </el-button>
      </el-empty>

      <el-tree
        v-else
        :data="tree"
        node-key="id"
        default-expand-all
        :expand-on-click-node="false"
        class="kp-tree__nodes"
      >
        <template #default="{ data }">
          <div class="kp-tree__node">
            <div class="kp-tree__main">
              <span class="kp-tree__name">{{ data.name }}</span>
              <span class="kp-tree__code">{{ data.code }}</span>
              <el-tag v-if="data.documentCount !== undefined" size="small" type="info" disable-transitions>
                文档 {{ data.documentCount }}
              </el-tag>
              <el-tag v-if="data.questionCount !== undefined" size="small" type="info" disable-transitions>
                题目 {{ data.questionCount }}
              </el-tag>
              <el-tag v-if="coverageOf(data) !== '未知'" size="small" :type="coverageTone(data)" disable-transitions>
                {{ coverageOf(data) }}
              </el-tag>
              <el-tag v-if="data.difficulty" size="small" type="info" disable-transitions>
                {{ difficultyLabel(data.difficulty) }}
              </el-tag>
              <span v-if="data.aliases && data.aliases.length" class="kp-tree__aliases">
                别名：{{ data.aliases.join('、') }}
              </span>
            </div>
            <span class="kp-tree__actions">
              <el-button v-if="canCreate" link type="primary" @click.stop="openCreate(data)">新增子级</el-button>
              <el-button v-if="canCreate" link type="primary" @click.stop="openEdit(data)">编辑</el-button>
              <el-button v-if="canCreate" link type="danger" @click.stop="handleRemove(data)">停用</el-button>
            </span>
          </div>
        </template>
      </el-tree>
    </div>

    <el-dialog
      v-model="editVisible"
      :title="editTarget ? '编辑知识点' : '新增知识点'"
      width="520px"
      destroy-on-close
    >
      <el-form label-width="88px">
        <el-form-item label="稳定 ID" required>
          <el-input
            v-model="form.code"
            :disabled="!!editTarget"
            placeholder="KP_MATH1_CALC_007"
            maxlength="64"
          />
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="form.name" maxlength="128" placeholder="如：拉格朗日中值定理" />
        </el-form-item>
        <el-form-item label="父节点">
          <el-select v-model="form.parentId" clearable filterable class="kp-tree__full" placeholder="不选则为根节点">
            <el-option
              v-for="option in nodeOptions"
              :key="option.id"
              :label="option.label"
              :value="option.id"
              :disabled="option.id === editTarget?.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="别名">
          <el-select
            v-model="form.aliases"
            multiple
            filterable
            allow-create
            default-first-option
            class="kp-tree__full"
            placeholder="输入后回车即可新增别名"
          />
        </el-form-item>
        <el-form-item label="难度">
          <el-select v-model="form.difficulty" class="kp-tree__full" clearable>
            <el-option label="易" value="EASY" />
            <el-option label="中" value="MEDIUM" />
            <el-option label="难" value="HARD" />
          </el-select>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" :max="9999" controls-position="right" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="1000" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="importVisible" title="导入知识点" width="560px" destroy-on-close>
      <p class="kp-tree__tip">
        后端接收裸文本：JSON 数组，或含 <code>items</code> 列表的 YAML；每条至少要有
        <code>code</code>（稳定 ID）与 <code>name</code>。
      </p>
      <el-input
        v-model="importText"
        type="textarea"
        :rows="8"
        placeholder='[{"code":"KP_MATH1_CALC_013","name":"泰勒公式"}]'
      />
      <div v-if="importResult" class="kp-tree__import-result">
        <p>
          新增 {{ importResult.created }} 条，更新 {{ importResult.updated }} 条，跳过
          {{ importResult.skipped }} 条，失败 {{ importResult.errors.length }} 条
        </p>
        <ul v-if="importResult.errors.length">
          <li v-for="(reason, index) in importResult.errors" :key="index">{{ reason }}</li>
        </ul>
      </div>
      <template #footer>
        <el-button @click="importVisible = false">关闭</el-button>
        <el-button type="primary" :loading="importing" @click="handleImport">开始导入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.kp-tree__toolbar {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.kp-tree__alert {
  margin-bottom: 10px;
}

.kp-tree__body {
  min-height: 240px;
}

.kp-tree__nodes :deep(.el-tree-node__content) {
  height: auto;
  min-height: 32px;
  align-items: flex-start;
  padding: 2px 0;
}

.kp-tree__node {
  display: flex;
  align-items: flex-start;
  gap: 4px 10px;
  flex-wrap: wrap;
  width: 100%;
  padding: 4px 0;
  font-size: 12px;
  min-width: 0;
}

.kp-tree__main {
  display: flex;
  align-items: center;
  gap: 4px 8px;
  flex-wrap: wrap;
  flex: 1 1 260px;
  min-width: 0;
}

.kp-tree__main :deep(.el-tag) {
  flex: 0 0 auto;
}

.kp-tree__name {
  font-size: 13px;
  font-weight: 500;
  color: #1f2b26;
}

.kp-tree__code {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11px;
  color: var(--app-color-text-muted);
}

.kp-tree__aliases {
  color: var(--app-color-text-muted);
}

.kp-tree__actions {
  margin-left: auto;
  display: flex;
  gap: 2px;
  flex: 0 0 auto;
  white-space: nowrap;
}

.kp-tree__full {
  width: 100%;
}

.kp-tree__tip {
  margin: 0 0 8px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--app-color-text-secondary);
}

.kp-tree__import-result {
  margin-top: 10px;
  font-size: 12px;
  color: #4a5b53;
}

.kp-tree__import-result ul {
  margin: 6px 0 0;
  padding-left: 18px;
  color: var(--app-color-danger);
}
</style>
