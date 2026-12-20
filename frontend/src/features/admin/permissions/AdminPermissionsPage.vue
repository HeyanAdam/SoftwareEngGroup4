<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AdminPageHeader from '../layout/components/AdminPageHeader.vue'
import {
  createPermission,
  listPermissions,
  removePermission,
  updatePermission,
} from '../api/admin.api'
import type { SysPermission } from '../api/admin.types'
import { ApiError } from '../../../shared/api/request'
import {
  groupPermissions,
  moduleOfPermission,
} from '../roles/components/permissionModules'

const permissions = ref<SysPermission[]>([])
const loading = ref(false)
const keyword = ref('')

/** 只读行：模块顺序 + 模块内 sort/id 顺序，和后端字典一致 */
const rows = computed<SysPermission[]>(() =>
  groupPermissions(permissions.value).flatMap((group) => group.permissions),
)

const filteredRows = computed(() => {
  const query = keyword.value.trim().toLowerCase()
  if (!query) return rows.value
  return rows.value.filter(
    (permission) =>
      permission.permCode.toLowerCase().includes(query) ||
      permission.permName.toLowerCase().includes(query) ||
      moduleOfPermission(permission.permCode).includes(keyword.value.trim()),
  )
})

/** 统计口径：全量字典，不随筛选变化 */
const moduleCount = computed(
  () => new Set(permissions.value.map((permission) => moduleOfPermission(permission.permCode))).size,
)

function resetKeyword(): void {
  keyword.value = ''
}

async function loadPermissions(): Promise<void> {
  loading.value = true
  try {
    permissions.value = (await listPermissions()) ?? []
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '权限字典加载失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

// ==================== 新建 / 编辑 / 删除 ====================

interface PermissionForm {
  permCode: string
  permName: string
  permType: string
  parentId: number | null
  path: string | null
  sort: number | null
}

const dialogVisible = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)

const form = ref<PermissionForm>(emptyForm())

function emptyForm(): PermissionForm {
  return { permCode: '', permName: '', permType: 'API', parentId: null, path: null, sort: null }
}

function openCreate(): void {
  editingId.value = null
  form.value = emptyForm()
  dialogVisible.value = true
}

function openEdit(row: SysPermission): void {
  editingId.value = row.id
  form.value = {
    permCode: row.permCode,
    permName: row.permName,
    permType: row.permType,
    parentId: row.parentId,
    path: row.path ?? null,
    sort: row.sort,
  }
  dialogVisible.value = true
}

async function submit(): Promise<void> {
  if (!form.value.permName.trim()) {
    ElMessage.warning('请填写权限名称')
    return
  }
  saving.value = true
  try {
    if (editingId.value == null) {
      await createPermission({
        permCode: form.value.permCode.trim(),
        permName: form.value.permName.trim(),
        permType: form.value.permType,
        parentId: form.value.parentId,
        path: form.value.path,
        sort: form.value.sort,
      })
      ElMessage.success('权限点已创建')
    } else {
      await updatePermission(editingId.value, {
        permName: form.value.permName.trim(),
        permType: form.value.permType,
        parentId: form.value.parentId,
        path: form.value.path,
        sort: form.value.sort,
      })
      ElMessage.success('权限点已更新')
    }
    dialogVisible.value = false
    await loadPermissions()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '保存失败，请稍后重试')
  } finally {
    saving.value = false
  }
}

async function remove(row: SysPermission): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认删除权限点「${row.permName}」（${row.permCode}）？删除后将解除与所有角色的绑定。`,
      '删除权限点',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await removePermission(row.id)
    ElMessage.success('权限点已删除')
    await loadPermissions()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '删除失败，请稍后重试')
  }
}

onMounted(() => {
  void loadPermissions()
})
</script>

<template>
  <div class="admin-permissions">
    <AdminPageHeader
      title="权限字典"
      description="系统全部权限码的维护清单，模块按权限码前缀归类，支持新增、编辑与删除。"
    >
      <template #actions>
        <el-button :loading="loading" @click="loadPermissions">刷新</el-button>
        <el-button type="primary" @click="openCreate">新建权限点</el-button>
      </template>
    </AdminPageHeader>

    <div class="admin-permissions__stats">
      <div class="admin-permissions__stat">
        <span class="admin-permissions__stat-value">{{ permissions.length }}</span>
        <span class="admin-permissions__stat-label">条权限码</span>
      </div>
      <div class="admin-permissions__stat">
        <span class="admin-permissions__stat-value">{{ moduleCount }}</span>
        <span class="admin-permissions__stat-label">个模块</span>
      </div>
      <div class="admin-permissions__search">
        <el-input
          v-model="keyword"
          placeholder="搜索权限码 / 名称 / 模块"
          clearable
          @clear="resetKeyword"
        />
      </div>
    </div>

    <el-table
      v-loading="loading"
      :data="filteredRows"
      row-key="id"
      border
      stripe
      class="admin-permissions__table"
    >
      <el-table-column label="模块" width="120">
        <template #default="{ row }">
          <el-tag size="small" type="info" disable-transitions>
            {{ moduleOfPermission(row.permCode) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="permCode" label="权限码" min-width="200">
        <template #default="{ row }">
          <code class="admin-permissions__code">{{ row.permCode }}</code>
        </template>
      </el-table-column>
      <el-table-column prop="permName" label="权限名称" min-width="160" />
      <el-table-column prop="permType" label="权限类型" width="110" />
      <el-table-column prop="sort" label="排序号" width="96" align="right" />
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="没有匹配的权限码" :image-size="80" />
      </template>
    </el-table>

    <p class="admin-permissions__foot">
      <span v-if="keyword.trim()">筛选出 {{ filteredRows.length }} 条 / </span>
      共 {{ permissions.length }} 条权限码，{{ moduleCount }} 个模块
    </p>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId == null ? '新建权限点' : '编辑权限点'"
      width="480px"
      :close-on-click-modal="false"
    >
      <el-form label-position="top" :model="form">
        <el-form-item label="权限码">
          <el-input
            v-model="form.permCode"
            placeholder="如 study-plan:view"
            :disabled="editingId != null"
          />
        </el-form-item>
        <el-form-item label="权限名称">
          <el-input v-model="form.permName" placeholder="如 查看学习计划" />
        </el-form-item>
        <el-form-item label="权限类型">
          <el-select v-model="form.permType" style="width: 100%">
            <el-option label="API 接口" value="API" />
            <el-option label="BUTTON 按钮" value="BUTTON" />
            <el-option label="MENU 菜单" value="MENU" />
          </el-select>
        </el-form-item>
        <el-form-item label="上级权限 ID（可留空）">
          <el-input-number v-model="form.parentId" :min="0" controls-position="right" />
        </el-form-item>
        <el-form-item label="前端路径（可留空）">
          <el-input v-model="form.path" placeholder="如 /study-plan" />
        </el-form-item>
        <el-form-item label="排序号">
          <el-input-number v-model="form.sort" :min="0" controls-position="right" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.admin-permissions__stats {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
  flex-wrap: wrap;
}

.admin-permissions__stat {
  display: flex;
  align-items: baseline;
  gap: 6px;
  padding: 8px 14px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 16px;
  background: var(--app-gradient-surface);
}

.admin-permissions__stat-value {
  font-size: 22px;
  font-weight: 600;
  color: var(--app-color-primary);
}

.admin-permissions__stat-label {
  font-size: 12px;
  color: #64756d;
}

.admin-permissions__search {
  width: 260px;
  margin-left: auto;
}

.admin-permissions__table {
  width: 100%;
  background: var(--app-gradient-surface);
}

.admin-permissions__code {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
  color: #33413b;
}

.admin-permissions__foot {
  margin: 12px 0 0;
  font-size: 12px;
  color: #93a09a;
}

@media (max-width: 1024px) {
  .admin-permissions__search {
    width: 100%;
    margin-left: 0;
  }
}
</style>
