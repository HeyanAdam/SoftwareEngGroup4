<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError } from '../../../shared/api/request'
import {
  createDictItem,
  createDictType,
  listDictItems,
  listDictTypes,
  removeDictItem,
  removeDictType,
  updateDictItem,
  updateDictType,
} from '../api/admin.api'
import type {
  DictItemPayload,
  DictTypePayload,
  SysDictItem,
  SysDictType,
} from '../api/admin.types'

const types = ref<SysDictType[]>([])
const items = ref<SysDictItem[]>([])
const selectedType = ref<SysDictType | null>(null)
const loadingTypes = ref(false)
const loadingItems = ref(false)
const saving = ref(false)
const typeDialog = ref(false)
const itemDialog = ref(false)
const editingTypeId = ref<number | null>(null)
const editingItemId = ref<number | null>(null)

const typeForm = reactive<DictTypePayload>({
  dictType: '',
  dictName: '',
  status: 1,
  remark: '',
})
const itemForm = reactive<DictItemPayload>({
  dictType: '',
  dictLabel: '',
  dictValue: '',
  tagType: '',
  sortNo: 0,
  status: 1,
  remark: '',
})

const selectedTypeName = computed(() => selectedType.value?.dictName ?? '请选择字典类型')

function messageOf(error: unknown, fallback: string): string {
  return error instanceof ApiError ? error.message : fallback
}

async function loadTypes(preferredType?: string): Promise<void> {
  loadingTypes.value = true
  try {
    types.value = (await listDictTypes()) ?? []
    const target = types.value.find((item) => item.dictType === preferredType)
      ?? types.value.find((item) => item.id === selectedType.value?.id)
      ?? types.value[0]
    selectedType.value = target ?? null
    await loadItems()
  } catch (error) {
    ElMessage.error(messageOf(error, '字典类型加载失败'))
  } finally {
    loadingTypes.value = false
  }
}

async function loadItems(): Promise<void> {
  if (!selectedType.value) {
    items.value = []
    return
  }
  loadingItems.value = true
  try {
    items.value = (await listDictItems(selectedType.value.dictType)) ?? []
  } catch (error) {
    ElMessage.error(messageOf(error, '字典项加载失败'))
  } finally {
    loadingItems.value = false
  }
}

async function selectType(row: SysDictType): Promise<void> {
  selectedType.value = row
  await loadItems()
}

function openType(row?: SysDictType): void {
  editingTypeId.value = row?.id ?? null
  Object.assign(typeForm, {
    dictType: row?.dictType ?? '',
    dictName: row?.dictName ?? '',
    status: row?.status ?? 1,
    remark: row?.remark ?? '',
  })
  typeDialog.value = true
}

async function saveType(): Promise<void> {
  if (!typeForm.dictType.trim() || !typeForm.dictName.trim()) {
    ElMessage.warning('请填写字典类型和名称')
    return
  }
  saving.value = true
  try {
    const payload: DictTypePayload = {
      dictType: typeForm.dictType.trim(),
      dictName: typeForm.dictName.trim(),
      status: typeForm.status,
      remark: typeForm.remark?.trim() || null,
    }
    const result = editingTypeId.value == null
      ? await createDictType(payload)
      : await updateDictType(editingTypeId.value, payload)
    typeDialog.value = false
    ElMessage.success('字典类型已保存')
    await loadTypes(result.dictType)
  } catch (error) {
    ElMessage.error(messageOf(error, '字典类型保存失败'))
  } finally {
    saving.value = false
  }
}

async function deleteType(row: SysDictType): Promise<void> {
  try {
    await ElMessageBox.confirm(`确定删除“${row.dictName}”及其字典项？`, '删除字典类型', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
    await removeDictType(row.id)
    ElMessage.success('字典类型已删除')
    selectedType.value = null
    await loadTypes()
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    ElMessage.error(messageOf(error, '字典类型删除失败'))
  }
}

function openItem(row?: SysDictItem): void {
  if (!selectedType.value) {
    ElMessage.warning('请先选择字典类型')
    return
  }
  editingItemId.value = row?.id ?? null
  Object.assign(itemForm, {
    dictType: selectedType.value.dictType,
    dictLabel: row?.dictLabel ?? '',
    dictValue: row?.dictValue ?? '',
    tagType: row?.tagType ?? '',
    sortNo: row?.sortNo ?? 0,
    status: row?.status ?? 1,
    remark: row?.remark ?? '',
  })
  itemDialog.value = true
}

async function saveItem(): Promise<void> {
  if (!itemForm.dictLabel.trim() || !itemForm.dictValue.trim()) {
    ElMessage.warning('请填写字典标签和值')
    return
  }
  saving.value = true
  try {
    const payload: DictItemPayload = {
      dictType: itemForm.dictType,
      dictLabel: itemForm.dictLabel.trim(),
      dictValue: itemForm.dictValue.trim(),
      tagType: itemForm.tagType?.trim() || null,
      sortNo: itemForm.sortNo,
      status: itemForm.status,
      remark: itemForm.remark?.trim() || null,
    }
    if (editingItemId.value == null) {
      await createDictItem(payload)
    } else {
      await updateDictItem(editingItemId.value, payload)
    }
    itemDialog.value = false
    ElMessage.success('字典项已保存')
    await loadItems()
  } catch (error) {
    ElMessage.error(messageOf(error, '字典项保存失败'))
  } finally {
    saving.value = false
  }
}

async function deleteItem(row: SysDictItem): Promise<void> {
  try {
    await ElMessageBox.confirm(`确定删除字典项“${row.dictLabel}”？`, '删除字典项', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
    await removeDictItem(row.id)
    ElMessage.success('字典项已删除')
    await loadItems()
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    ElMessage.error(messageOf(error, '字典项删除失败'))
  }
}

onMounted(() => {
  void loadTypes()
})
</script>

<template>
  <section class="dictionary-page">
    <header class="dictionary-page__header">
      <div>
        <h1>通用数据字典</h1>
        <p>统一维护状态、题型、难度等可复用枚举，业务接口按字典类型读取启用项。</p>
      </div>
      <el-button type="primary" @click="openType()">新建字典类型</el-button>
    </header>

    <div class="dictionary-page__grid">
      <el-card shadow="never">
        <template #header>字典类型</template>
        <el-table
          v-loading="loadingTypes"
          :data="types"
          highlight-current-row
          :current-row-key="selectedType?.id"
          row-key="id"
          @current-change="(row: SysDictType) => row && selectType(row)"
        >
          <el-table-column prop="dictName" label="名称" />
          <el-table-column prop="dictType" label="类型编码" />
          <el-table-column label="操作" width="120">
            <template #default="{ row }">
              <el-button link type="primary" @click.stop="openType(row)">编辑</el-button>
              <el-button link type="danger" @click.stop="deleteType(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card shadow="never">
        <template #header>
          <div class="dictionary-page__card-head">
            <span>{{ selectedTypeName }}</span>
            <el-button type="primary" size="small" @click="openItem()">新建字典项</el-button>
          </div>
        </template>
        <el-table v-loading="loadingItems" :data="items" row-key="id">
          <el-table-column prop="dictLabel" label="标签" min-width="110" />
          <el-table-column prop="dictValue" label="值" min-width="120" />
          <el-table-column prop="tagType" label="样式" width="100" />
          <el-table-column prop="sortNo" label="排序" width="70" />
          <el-table-column label="状态" width="80">
            <template #default="{ row }">{{ row.status === 1 ? '启用' : '停用' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="130">
            <template #default="{ row }">
              <el-button link type="primary" @click="openItem(row)">编辑</el-button>
              <el-button link type="danger" @click="deleteItem(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </div>

    <el-dialog v-model="typeDialog" :title="editingTypeId == null ? '新建字典类型' : '编辑字典类型'" width="520px">
      <el-form label-width="90px">
        <el-form-item label="类型编码" required>
          <el-input v-model="typeForm.dictType" maxlength="64" />
        </el-form-item>
        <el-form-item label="显示名称" required>
          <el-input v-model="typeForm.dictName" maxlength="64" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="typeForm.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="typeForm.remark" type="textarea" maxlength="255" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="typeDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveType">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="itemDialog" :title="editingItemId == null ? '新建字典项' : '编辑字典项'" width="560px">
      <el-form label-width="90px">
        <el-form-item label="字典类型">
          <el-input :model-value="itemForm.dictType" disabled />
        </el-form-item>
        <el-form-item label="显示标签" required>
          <el-input v-model="itemForm.dictLabel" maxlength="64" />
        </el-form-item>
        <el-form-item label="存储值" required>
          <el-input v-model="itemForm.dictValue" maxlength="128" />
        </el-form-item>
        <el-form-item label="标签样式">
          <el-select v-model="itemForm.tagType" clearable>
            <el-option label="primary" value="primary" />
            <el-option label="success" value="success" />
            <el-option label="warning" value="warning" />
            <el-option label="danger" value="danger" />
            <el-option label="info" value="info" />
          </el-select>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="itemForm.sortNo" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="itemForm.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="itemForm.remark" type="textarea" maxlength="255" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="itemDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveItem">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.dictionary-page {
  padding: 20px;
}

.dictionary-page__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 18px;
}

.dictionary-page__header h1 {
  margin: 0 0 6px;
  font-size: 22px;
}

.dictionary-page__header p {
  margin: 0;
  color: #667085;
}

.dictionary-page__grid {
  display: grid;
  grid-template-columns: minmax(300px, 0.85fr) minmax(440px, 1.4fr);
  gap: 16px;
}

.dictionary-page__card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

@media (max-width: 900px) {
  .dictionary-page__grid {
    grid-template-columns: 1fr;
  }
}
</style>
