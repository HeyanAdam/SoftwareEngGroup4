<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppPageHeader from '../../../shared/components/AppPageHeader.vue'
import AppSearchInput from '../../../shared/components/AppSearchInput.vue'
import AppStatusTag from '../../../shared/components/AppStatusTag.vue'
import AppEmptyState from '../../../shared/components/AppEmptyState.vue'
import { listAuditLogs, listLoginLogs, restoreAuditLog } from '../api/admin.api'
import type { AdminAuditLog, AdminLoginLog } from '../api/admin.types'
import { ApiError } from '../../../shared/api/request'
import { useAdminAuthStore } from '../../../app/stores/adminAuth'
import { PERMISSIONS } from '../../../shared/constants/permissions'
import { formatLoginTime, isLoginSuccess } from './logUtils'

const ACCOUNT_MAX = 50
const DEFAULT_LIMIT = 20
const LIMIT_OPTIONS = [10, 20, 50, 100]

/** 标签页标识，与 el-tab-pane 的 name 对应 */
const TAB_LOGIN = 'login'
const TAB_AUDIT = 'audit'

const activeTab = ref<string>(TAB_LOGIN)

/* ==================== 登录日志 ==================== */

const account = ref('')
const limit = ref<number>(DEFAULT_LIMIT)
const logs = ref<AdminLoginLog[]>([])
const loading = ref(false)
/** 上次查询条件，用于表尾说明，避免把未提交的输入当成结果口径 */
const queriedAccount = ref('')
const queriedLimit = ref<number>(DEFAULT_LIMIT)

const failedCount = computed(
  () => logs.value.filter((log) => !isLoginSuccess(log.success)).length,
)

async function loadLogs(): Promise<void> {
  loading.value = true
  const trimmed = account.value.trim()
  const safeLimit = LIMIT_OPTIONS.includes(limit.value) ? limit.value : DEFAULT_LIMIT
  try {
    logs.value = (await listLoginLogs({ account: trimmed || undefined, limit: safeLimit })) ?? []
    queriedAccount.value = trimmed
    queriedLimit.value = safeLimit
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '登录日志加载失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

function handleReset(): void {
  account.value = ''
  limit.value = DEFAULT_LIMIT
  void loadLogs()
}

/* ==================== 操作审计 ==================== */

const auditModule = ref('')
const auditAction = ref('')
const auditPageNum = ref(1)
const auditPageSize = ref<number>(DEFAULT_LIMIT)
const auditLogs = ref<AdminAuditLog[]>([])
const auditTotal = ref(0)
const auditLoading = ref(false)
/** 首次切换到审计标签页时才发起请求，避免进入页面产生额外查询 */
const auditLoaded = ref(false)

async function loadAuditLogs(): Promise<void> {
  auditLoading.value = true
  try {
    const page = await listAuditLogs({
      module: auditModule.value.trim() || undefined,
      action: auditAction.value.trim() || undefined,
      page_num: auditPageNum.value,
      page_size: auditPageSize.value,
    })
    auditLogs.value = page?.list ?? []
    auditTotal.value = page?.total ?? 0
    auditLoaded.value = true
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '操作审计加载失败，请稍后重试')
  } finally {
    auditLoading.value = false
  }
}

function handleAuditSearch(): void {
  auditPageNum.value = 1
  void loadAuditLogs()
}

function handleAuditReset(): void {
  auditModule.value = ''
  auditAction.value = ''
  auditPageNum.value = 1
  void loadAuditLogs()
}

function handleAuditPageChange(page: number): void {
  auditPageNum.value = page
  void loadAuditLogs()
}

function handleAuditSizeChange(size: number): void {
  auditPageSize.value = size
  auditPageNum.value = 1
  void loadAuditLogs()
}

/* ==================== 按日志恢复 ==================== */

const adminAuthStore = useAdminAuthStore()
/** 恢复是高危写操作，只有持 audit:restore 的角色才看到按钮 */
const canRestore = computed(() => adminAuthStore.hasPermission(PERMISSIONS.AUDIT_RESTORE))
/** 正在恢复的记录 id，用于单行 loading 与防重复点击 */
const restoringId = ref<number | null>(null)

/** 只有采集到变更前快照的记录才能回滚；其余行按钮置灰 */
function canRestoreRow(row: AdminAuditLog): boolean {
  return canRestore.value && row.beforeJson !== null && row.beforeJson !== undefined
}

async function handleRestore(row: AdminAuditLog): Promise<void> {
  if (restoringId.value !== null) return
  const target = `${row.resourceType || '未知资源'} / ${row.resourceId || '未知主键'}`
  const before = formatAuditPayload(row.beforeJson)
  try {
    await ElMessageBox.confirm(
      `将把 ${target} 回滚到该操作执行前的状态。\n变更前快照：${before}\n恢复本身也会写入一条审计记录，确定继续？`,
      '按日志恢复数据',
      {
        type: 'warning',
        confirmButtonText: '确认恢复',
        cancelButtonText: '取消',
      },
    )
  } catch {
    return
  }
  restoringId.value = row.id
  try {
    const result = await restoreAuditLog(row.id)
    const columns = result.restoredColumns?.length ? result.restoredColumns.join('、') : '无'
    ElMessage.success(
      `已恢复 ${result.resourceType || '资源'} / ${result.resourceId || '—'}，回写字段：${columns}`,
    )
    await loadAuditLogs()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '按日志恢复失败，请查看后端日志')
  } finally {
    restoringId.value = null
  }
}

/** 刷新当前标签页的数据 */
function refreshActiveTab(): void {
  if (activeTab.value === TAB_AUDIT) {
    void loadAuditLogs()
  } else {
    void loadLogs()
  }
}

const activeLoading = computed(() =>
  activeTab.value === TAB_AUDIT ? auditLoading.value : loading.value,
)

/**
 * 审计载荷可能为对象或字符串，统一转为可读文本。
 * 列表内截断展示，完整内容由列的悬浮提示承载。
 */
function formatAuditPayload(value: unknown): string {
  if (value === null || value === undefined || value === '') {
    return '—'
  }
  let text: string
  if (typeof value === 'string') {
    text = value
  } else {
    try {
      text = JSON.stringify(value)
    } catch {
      text = String(value)
    }
  }
  return text.length > 200 ? `${text.slice(0, 200)}…` : text
}

watch(activeTab, (tab) => {
  if (tab === TAB_AUDIT && !auditLoaded.value) {
    void loadAuditLogs()
  }
})

onMounted(() => {
  void loadLogs()
})
</script>

<template>
  <div class="admin-logs">
    <AppPageHeader
      title="日志审计"
      description="登录日志与操作审计集中查询；运行日志由后端按模块写入日志文件，不在本页展示。"
    >
      <template #actions>
        <el-button :loading="activeLoading" @click="refreshActiveTab">刷新</el-button>
      </template>
    </AppPageHeader>

    <el-tabs v-model="activeTab" class="admin-logs__tabs">
      <!-- ==================== 登录日志 ==================== -->
      <el-tab-pane label="登录日志" :name="TAB_LOGIN">
        <div class="admin-logs__filters">
          <AppSearchInput
            v-model="account"
            class="admin-logs__account"
            :maxlength="ACCOUNT_MAX"
            placeholder="账号（留空查询全部）"
            @search="loadLogs"
          />
          <el-select v-model="limit" class="admin-logs__limit" placeholder="条数">
            <el-option
              v-for="value in LIMIT_OPTIONS"
              :key="value"
              :label="`最近 ${value} 条`"
              :value="value"
            />
          </el-select>
          <el-button type="primary" :loading="loading" @click="loadLogs">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
          <span class="admin-logs__summary">
            共 {{ logs.length }} 条<span v-if="failedCount > 0">，其中失败 {{ failedCount }} 条</span>
          </span>
        </div>

        <el-table
          v-loading="loading"
          :data="logs"
          row-key="id"
          border
          stripe
          class="admin-logs__table"
        >
          <el-table-column label="登录时间" width="172">
            <template #default="{ row }">
              <span class="admin-logs__time">{{ formatLoginTime(row.createTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="account" label="账号" min-width="130">
            <template #default="{ row }">
              <span class="admin-logs__account-cell">{{ row.account || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="ipAddress" label="IP" width="136">
            <template #default="{ row }">{{ row.ipAddress || '—' }}</template>
          </el-table-column>
          <el-table-column
            prop="userAgent"
            label="User-Agent"
            min-width="220"
            show-overflow-tooltip
          >
            <template #default="{ row }">{{ row.userAgent || '—' }}</template>
          </el-table-column>
          <el-table-column label="结果" width="92" align="center">
            <template #default="{ row }">
              <AppStatusTag :type="isLoginSuccess(row.success) ? 'success' : 'danger'">
                {{ isLoginSuccess(row.success) ? '成功' : '失败' }}
              </AppStatusTag>
            </template>
          </el-table-column>
          <el-table-column label="失败原因" min-width="170" show-overflow-tooltip>
            <template #default="{ row }">
              <span :class="{ 'admin-logs__reason': !isLoginSuccess(row.success) }">
                {{ row.failureReason || '—' }}
              </span>
            </template>
          </el-table-column>
          <template #empty>
            <AppEmptyState
              compact
              :title="queriedAccount ? '该账号暂无登录记录' : '暂无登录日志'"
              description="调整账号或条数后重新查询"
            />
          </template>
        </el-table>

        <p class="admin-logs__foot">
          <span v-if="queriedAccount">账号「{{ queriedAccount }}」，</span>
          查询最近 {{ queriedLimit }} 条记录（服务端上限以接口为准）
        </p>
      </el-tab-pane>

      <!-- ==================== 操作审计 ==================== -->
      <el-tab-pane label="操作审计" :name="TAB_AUDIT">
        <div class="admin-logs__filters">
          <AppSearchInput
            v-model="auditModule"
            class="admin-logs__module"
            :maxlength="ACCOUNT_MAX"
            placeholder="模块（如 admin，留空查询全部）"
            @search="handleAuditSearch"
          />
          <AppSearchInput
            v-model="auditAction"
            class="admin-logs__action"
            :maxlength="ACCOUNT_MAX"
            placeholder="动作（如 ASSIGN_PERMISSIONS）"
            @search="handleAuditSearch"
          />
          <el-button type="primary" :loading="auditLoading" @click="handleAuditSearch">
            查询
          </el-button>
          <el-button @click="handleAuditReset">重置</el-button>
          <span class="admin-logs__summary">共 {{ auditTotal }} 条</span>
        </div>

        <el-table
          v-loading="auditLoading"
          :data="auditLogs"
          row-key="id"
          border
          stripe
          class="admin-logs__table"
        >
          <el-table-column label="操作时间" width="172">
            <template #default="{ row }">
              <span class="admin-logs__time">{{ formatLoginTime(row.createTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="模块" width="130">
            <template #default="{ row }">
              <AppStatusTag type="info">{{ row.module || '—' }}</AppStatusTag>
            </template>
          </el-table-column>
          <el-table-column label="动作" min-width="180" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="admin-logs__mono">{{ row.action || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="资源" min-width="160" show-overflow-tooltip>
            <template #default="{ row }">
              <span v-if="row.resourceType || row.resourceId">
                {{ row.resourceType || '—' }}<span v-if="row.resourceId"> / {{ row.resourceId }}</span>
              </span>
              <span v-else>—</span>
            </template>
          </el-table-column>
          <el-table-column label="操作人" width="96" align="center">
            <template #default="{ row }">{{ row.userId ?? '—' }}</template>
          </el-table-column>
          <el-table-column prop="ipAddress" label="IP" width="136">
            <template #default="{ row }">{{ row.ipAddress || '—' }}</template>
          </el-table-column>
          <el-table-column label="requestId" width="200" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="admin-logs__mono">{{ row.requestId || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="结果摘要" min-width="220" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="admin-logs__payload">{{ formatAuditPayload(row.afterJson) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="变更前快照" min-width="200" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="admin-logs__payload">{{ formatAuditPayload(row.beforeJson) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="恢复" width="110" align="center">
            <template #default="{ row }">
              <el-tooltip
                v-if="!canRestoreRow(row)"
                :content="
                  canRestore
                    ? '该条记录没有变更前快照（新增/删除类操作不可回滚）'
                    : '需要 audit:restore 权限'
                "
                placement="top"
              >
                <span>
                  <el-button size="small" disabled>按日志恢复</el-button>
                </span>
              </el-tooltip>
              <el-button
                v-else
                size="small"
                type="warning"
                plain
                :loading="restoringId === row.id"
                @click="handleRestore(row)"
              >
                按日志恢复
              </el-button>
            </template>
          </el-table-column>
          <template #empty>
            <AppEmptyState
              compact
              :title="auditLoaded ? '暂无符合条件的审计记录' : '暂无操作审计记录'"
              description="可调整模块或动作后重新查询"
            />
          </template>
        </el-table>

        <div class="admin-logs__pager">
          <el-pagination
            :current-page="auditPageNum"
            :page-size="auditPageSize"
            :total="auditTotal"
            :page-sizes="LIMIT_OPTIONS"
            layout="total, sizes, prev, pager, next, jumper"
            background
            @current-change="handleAuditPageChange"
            @size-change="handleAuditSizeChange"
          />
        </div>

        <p class="admin-logs__foot">
          审计记录存储于数据库，requestId 与后端运行日志中的同名字段一致，可用于交叉核对。
        </p>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<style scoped>
.admin-logs__tabs {
  margin-top: var(--app-space-1);
}

.admin-logs__filters {
  display: flex;
  align-items: center;
  gap: var(--app-space-2);
  margin-bottom: var(--app-space-3);
  flex-wrap: wrap;
}

.admin-logs__account {
  width: 240px;
}

.admin-logs__limit {
  width: 150px;
}

.admin-logs__module {
  width: 220px;
}

.admin-logs__action {
  width: 240px;
}

.admin-logs__summary {
  margin-left: auto;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.admin-logs__table {
  width: 100%;
  background: var(--app-color-surface);
}

.admin-logs__time,
.admin-logs__account-cell,
.admin-logs__mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: var(--app-font-size-xs);
}

.admin-logs__payload {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-secondary);
}

.admin-logs__reason {
  color: var(--app-color-danger);
}

.admin-logs__pager {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--app-space-3);
}

.admin-logs__foot {
  margin: var(--app-space-3) 0 0;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

@media (max-width: 1024px) {
  .admin-logs__account,
  .admin-logs__module,
  .admin-logs__action {
    width: 100%;
  }

  .admin-logs__summary {
    margin-left: 0;
  }
}
</style>
