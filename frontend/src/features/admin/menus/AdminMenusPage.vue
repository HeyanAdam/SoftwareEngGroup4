<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError } from '../../../shared/api/request'
import {
  createAdminMenu,
  listAdminMenus,
  removeAdminMenu,
  updateAdminMenu,
} from '../api/admin.api'
import type { MenuPayload, SysMenuRecord } from '../api/admin.types'

const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const rows = ref<SysMenuRecord[]>([])

const emptyForm = (): MenuPayload => ({
  parentId: null,
  menuKey: '',
  title: '',
  path: '',
  component: '',
  icon: '',
  menuType: 'MENU',
  permissionCodes: '',
  scope: 'USER',
  sortNo: 0,
  visible: 1,
  status: 1,
})

const form = reactive<MenuPayload>(emptyForm())

const parentOptions = computed(() => rows.value.filter((row) => (
  row.menuType === 'GROUP'
  && row.scope === form.scope
  && row.id !== editingId.value
)))

function messageOf(error: unknown, fallback: string): string {
  return error instanceof ApiError ? error.message : fallback
}

function isProtected(row: SysMenuRecord): boolean {
  return row.menuKey === 'admin-menus' || row.menuKey === 'admin-dictionaries'
}

async function load(): Promise<void> {
  loading.value = true
  try {
    rows.value = (await listAdminMenus()) ?? []
  } catch (error) {
    ElMessage.error(messageOf(error, '菜单加载失败'))
  } finally {
    loading.value = false
  }
}

function openCreate(): void {
  editingId.value = null
  Object.assign(form, emptyForm())
  dialogVisible.value = true
}

function openEdit(row: SysMenuRecord): void {
  editingId.value = row.id
  Object.assign(form, {
    parentId: row.parentId,
    menuKey: row.menuKey,
    title: row.title,
    path: row.path ?? '',
    component: row.component ?? '',
    icon: row.icon ?? '',
    menuType: row.menuType,
    permissionCodes: row.permissionCodes ?? '',
    scope: row.scope,
    sortNo: row.sortNo,
    visible: row.visible,
    status: row.status,
  })
  dialogVisible.value = true
}

function handleScopeChange(): void {
  const parentStillValid = parentOptions.value.some((item) => item.id === form.parentId)
  if (!parentStillValid) form.parentId = null
}

async function save(): Promise<void> {
  if (!form.menuKey.trim() || !form.title.trim()) {
    ElMessage.warning('请填写菜单标识和标题')
    return
  }
  saving.value = true
  try {
    const payload: MenuPayload = {
      ...form,
      parentId: form.parentId || null,
      menuKey: form.menuKey.trim(),
      title: form.title.trim(),
      path: form.path?.trim() || null,
      component: form.component?.trim() || null,
      icon: form.icon?.trim() || null,
      permissionCodes: form.permissionCodes?.trim() || null,
    }
    if (editingId.value == null) {
      await createAdminMenu(payload)
      ElMessage.success('菜单已创建，刷新页面后导航生效')
    } else {
      await updateAdminMenu(editingId.value, payload)
      ElMessage.success('菜单已更新，刷新页面后导航生效')
    }
    dialogVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(messageOf(error, '菜单保存失败'))
  } finally {
    saving.value = false
  }
}

async function remove(row: SysMenuRecord): Promise<void> {
  try {
    await ElMessageBox.confirm(`确定删除菜单“${row.title}”？`, '删除菜单', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
    await removeAdminMenu(row.id)
    ElMessage.success('菜单已删除')
    await load()
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    ElMessage.error(messageOf(error, '菜单删除失败'))
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <section class="admin-page">
    <header class="admin-page__header">
      <div>
        <h1>动态菜单</h1>
        <p>菜单树、路由和组件标识均由数据库下发；接口再按当前账号权限过滤。</p>
      </div>
      <el-button type="primary" @click="openCreate">新建菜单</el-button>
    </header>

    <el-table v-loading="loading" :data="rows" row-key="id" border>
      <el-table-column prop="id" label="ID" width="72" />
      <el-table-column prop="scope" label="范围" width="88" />
      <el-table-column prop="title" label="标题" min-width="120" />
      <el-table-column prop="menuKey" label="标识" min-width="160" />
      <el-table-column prop="menuType" label="类型" width="90" />
      <el-table-column prop="path" label="路由" min-width="180" />
      <el-table-column prop="component" label="组件" min-width="150" />
      <el-table-column prop="permissionCodes" label="权限码（任一命中）" min-width="200" />
      <el-table-column prop="sortNo" label="排序" width="78" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : 'info'">
            {{ row.status === 1 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" :disabled="isProtected(row)" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" :disabled="isProtected(row)" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId == null ? '新建菜单' : '编辑菜单'"
      width="min(720px, 94vw)"
      destroy-on-close
    >
      <el-form label-width="110px">
        <el-form-item label="所属范围">
          <el-radio-group v-model="form.scope" @change="handleScopeChange">
            <el-radio-button value="USER">学生端</el-radio-button>
            <el-radio-button value="ADMIN">管理端</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="父节点">
          <el-select v-model="form.parentId" clearable placeholder="顶级菜单">
            <el-option
              v-for="item in parentOptions"
              :key="item.id"
              :label="`${item.title} (${item.menuKey})`"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="菜单标识" required>
          <el-input v-model="form.menuKey" maxlength="64" />
        </el-form-item>
        <el-form-item label="显示标题" required>
          <el-input v-model="form.title" maxlength="64" />
        </el-form-item>
        <el-form-item label="节点类型">
          <el-radio-group v-model="form.menuType">
            <el-radio-button value="MENU">页面</el-radio-button>
            <el-radio-button value="GROUP">分组</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="路由路径">
          <el-input v-model="form.path" placeholder="/example" />
        </el-form-item>
        <el-form-item label="组件注册键">
          <el-input v-model="form.component" placeholder="必须在前端组件注册表中存在" />
        </el-form-item>
        <el-form-item label="权限码">
          <el-input
            v-model="form.permissionCodes"
            placeholder="逗号分隔，任一命中即可见；留空表示登录可见"
          />
          <div class="admin-menus__hint">
            特殊值 admin:* 表示「有任意后台能力即可见」（后台入口用的就是它，避免把入口写死成 admin:user:list）。
          </div>
        </el-form-item>
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="排序">
              <el-input-number v-model="form.sortNo" :min="0" :max="9999" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="可见">
              <el-switch v-model="form.visible" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="启用">
              <el-switch v-model="form.status" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.admin-page {
  padding: 20px;
}

.admin-page__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 18px;
}

.admin-page__header h1 {
  margin: 0 0 6px;
  font-size: 22px;
}

.admin-page__header p {
  margin: 0;
  color: #667085;
}

.admin-menus__hint {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.5;
  color: #98a2b3;
}
</style>
