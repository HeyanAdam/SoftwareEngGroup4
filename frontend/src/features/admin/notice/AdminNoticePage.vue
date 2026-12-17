<template>
  <div class="admin-notice">
    <AppPageHeader title="通知发布" description="发布政策 / 院校 / 考试通知：先落库，再经 outbox 投递 MQ，生成学生站内通知。">
      <template #actions>
        <el-button type="primary" :disabled="!canPublish" @click="openCreate">新建通知</el-button>
      </template>
    </AppPageHeader>

    <AppSectionCard
      title="通知列表"
      :description="canPublish ? '草稿只有后台可见；发布后学生端才能查到。' : '当前账号没有 notice:publish 权限'"
    >
      <template #actions>
        <el-select v-model="statusFilter" size="small" class="admin-notice__filter" @change="load(1)">
          <el-option label="全部状态" value="" />
          <el-option label="草稿" value="DRAFT" />
          <el-option label="已发布" value="PUBLISHED" />
        </el-select>
        <el-select v-model="categoryFilter" size="small" class="admin-notice__filter" @change="load(1)">
          <el-option label="全部分类" value="" />
          <el-option label="政策" value="POLICY" />
          <el-option label="院校" value="SCHOOL" />
          <el-option label="考试" value="EXAM" />
        </el-select>
      </template>

      <AppAsyncState
        :loading="loading"
        :loading-rows="4"
        :error="errorText"
        :empty="!loading && !errorText && rows.length === 0"
        empty-title="还没有通知"
        empty-description="点右上角「新建通知」写第一条，保存后先存草稿。"
        @retry="load(page)"
      >
        <el-table :data="rows" size="small" border class="admin-notice__table">
          <el-table-column prop="title" label="标题" min-width="240" show-overflow-tooltip />
          <el-table-column label="分类" width="80">
            <template #default="{ row }">{{ CATEGORY_META[row.category as NoticeCategory]?.label ?? row.category }}</template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag :type="row.publishStatus === 'PUBLISHED' ? 'success' : 'info'" size="small" effect="plain">
                {{ row.publishStatus === 'PUBLISHED' ? '已发布' : '草稿' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="发布时间" width="150">
            <template #default="{ row }">{{ formatDateTime(row.publishAt) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="190" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" :disabled="!canPublish" @click="openEdit(row.id)">编辑</el-button>
              <el-button
                v-if="row.publishStatus !== 'PUBLISHED'"
                link
                type="primary"
                :disabled="!canPublish"
                @click="publish(row.id)"
              >
                发布
              </el-button>
              <el-button link @click="preview(row.id)">预览</el-button>
            </template>
          </el-table-column>
        </el-table>

        <div v-if="total > size" class="admin-notice__pager">
          <el-pagination
            layout="prev, pager, next"
            :current-page="page"
            :page-size="size"
            :total="total"
            background
            @current-change="load"
          />
        </div>
      </AppAsyncState>
    </AppSectionCard>

    <el-dialog v-model="dialogOpen" :title="editingId ? '编辑通知' : '新建通知'" width="620px">
      <el-form :model="form" label-width="84px" class="admin-notice__form">
        <el-form-item label="标题" required>
          <el-input v-model="form.title" maxlength="200" show-word-limit placeholder="如：2027 考研报名时间参考安排" />
        </el-form-item>
        <el-form-item label="分类" required>
          <el-select v-model="form.category" class="admin-notice__full">
            <el-option label="政策" value="POLICY" />
            <el-option label="院校" value="SCHOOL" />
            <el-option label="考试" value="EXAM" />
          </el-select>
        </el-form-item>
        <el-form-item label="关联院校">
          <el-select v-model="form.schoolId" class="admin-notice__full" clearable filterable placeholder="可不选">
            <el-option v-for="s in schoolOptions" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="摘要">
          <el-input v-model="form.summary" maxlength="500" show-word-limit placeholder="一句话说明这条通知对考生有什么用" />
        </el-form-item>
        <el-form-item label="正文" required>
          <el-input v-model="form.content" type="textarea" :rows="8" placeholder="正文内容；真实通知请写清依据与日期" />
        </el-form-item>
        <el-form-item label="来源链接">
          <el-input v-model="form.sourceUrl" placeholder="官方公告原文 URL，学生详情页会显示「查看官方原文」" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存草稿</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="previewOpen" :title="previewItem?.title ?? '通知预览'" size="42%">
      <p v-if="previewItem" class="admin-notice__preview-meta">
        {{ CATEGORY_META[previewItem.category]?.label ?? previewItem.category }} ·
        {{ previewItem.publishStatus === 'PUBLISHED' ? '已发布' : '草稿' }} ·
        {{ formatDateTime(previewItem.publishAt) }}
      </p>
      <p v-if="previewItem?.summary" class="admin-notice__preview-summary">{{ previewItem.summary }}</p>
      <div class="admin-notice__preview-content">{{ previewItem?.content }}</div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
/**
 * 后台通知发布页（建议挂载 /admin/notices，权限 notice:publish）。
 *
 * 发布动作只调一个接口：后端在事务里更新状态 + 写 outbox，消费者幂等生成站内通知，
 * 前端不需要知道 MQ 细节，也不允许在这里「先发通知再落库」。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppPageHeader from '../../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../../shared/components/AppSectionCard.vue'
import AppAsyncState from '../../../shared/components/AppAsyncState.vue'
import { ApiError } from '../../../shared/api/request'
import { useAdminAuthStore } from '../../../app/stores/adminAuth'
import { listSchools } from '../../school/api/school.api'
import {
  CATEGORY_META,
  formatDateTime,
  type NoticeCategory,
  type NoticeDetail,
} from '../../noticecalendar/types'
import {
  adminCreateNotice,
  adminGetNotice,
  adminListNotices,
  adminPublishNotice,
  adminUpdateNotice,
  type NoticeAdminSummary,
  type NoticeSavePayload,
} from './api/noticeAdmin.api'

const adminAuthStore = useAdminAuthStore()
const canPublish = computed(() => adminAuthStore.hasPermission('notice:publish'))

const rows = ref<NoticeAdminSummary[]>([])
const loading = ref(false)
const errorText = ref('')
const page = ref(1)
const size = 10
const total = ref(0)
const statusFilter = ref('')
const categoryFilter = ref('')

const dialogOpen = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const form = reactive<NoticeSavePayload>({
  title: '',
  category: 'POLICY',
  schoolId: null,
  summary: '',
  content: '',
  sourceUrl: '',
})

const previewOpen = ref(false)
const previewItem = ref<NoticeDetail | null>(null)
const schoolOptions = ref<Array<{ id: number; name: string }>>([])

async function load(nextPage = 1): Promise<void> {
  page.value = nextPage
  loading.value = true
  errorText.value = ''
  try {
    const result = await adminListNotices({
      status: statusFilter.value || undefined,
      category: categoryFilter.value || undefined,
      page: nextPage,
      size,
    })
    rows.value = result.items
    total.value = result.total
  } catch (error) {
    errorText.value = error instanceof ApiError ? error.message : '通知列表加载失败'
  } finally {
    loading.value = false
  }
}

function resetForm(): void {
  form.title = ''
  form.category = 'POLICY'
  form.schoolId = null
  form.summary = ''
  form.content = ''
  form.sourceUrl = ''
}

function openCreate(): void {
  editingId.value = null
  resetForm()
  dialogOpen.value = true
}

async function openEdit(id: number): Promise<void> {
  try {
    const detail = await adminGetNotice(id)
    editingId.value = id
    form.title = detail.title
    form.category = detail.category
    form.schoolId = detail.schoolId
    form.summary = detail.summary ?? ''
    form.content = detail.content ?? ''
    form.sourceUrl = detail.sourceUrl ?? ''
    dialogOpen.value = true
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '通知详情加载失败')
  }
}

async function save(): Promise<void> {
  if (!form.title.trim() || !form.content.trim()) {
    ElMessage.warning('标题和正文都要填写')
    return
  }
  saving.value = true
  try {
    const payload: NoticeSavePayload = {
      title: form.title.trim(),
      category: form.category,
      schoolId: form.schoolId,
      summary: form.summary.trim(),
      content: form.content,
      sourceUrl: form.sourceUrl.trim(),
    }
    if (editingId.value) {
      await adminUpdateNotice(editingId.value, payload)
      ElMessage.success('已保存')
    } else {
      await adminCreateNotice(payload)
      ElMessage.success('已保存为草稿')
    }
    dialogOpen.value = false
    await load(page.value)
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function publish(id: number): Promise<void> {
  try {
    await ElMessageBox.confirm(
      '发布后学生端立即可见，并向全部学生生成一条站内通知。确认发布？',
      '发布通知',
      { type: 'warning', confirmButtonText: '发布', cancelButtonText: '再想想' },
    )
  } catch {
    return
  }
  try {
    await adminPublishNotice(id)
    ElMessage.success('已发布，站内通知已进入投递队列')
    await load(page.value)
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '发布失败')
  }
}

async function preview(id: number): Promise<void> {
  try {
    previewItem.value = await adminGetNotice(id)
    previewOpen.value = true
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '预览失败')
  }
}

onMounted(async () => {
  await load(1)
  try {
    const result = await listSchools({ page: 1, size: 100 })
    schoolOptions.value = result.items.map((item) => ({ id: item.id, name: item.name }))
  } catch {
    schoolOptions.value = []
  }
})
</script>

<style scoped>
.admin-notice {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.admin-notice__filter {
  width: 110px;
}

.admin-notice__table {
  --el-table-border-color: var(--app-color-border);
  --el-table-header-bg-color: var(--app-color-surface-soft);
  --el-table-header-text-color: var(--app-color-text-secondary);
}

.admin-notice__pager {
  display: flex;
  justify-content: center;
  margin-top: var(--app-space-4);
}

.admin-notice__form {
  padding-right: var(--app-space-2);
}

.admin-notice__full {
  width: 100%;
}

.admin-notice__preview-meta {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.admin-notice__preview-summary {
  margin-top: var(--app-space-3);
  padding: var(--app-space-3);
  border-radius: var(--app-radius-sm);
  background: var(--app-color-surface-soft);
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);
}

.admin-notice__preview-content {
  margin-top: var(--app-space-4);
  font-size: var(--app-font-size-sm);
  line-height: 1.9;
  white-space: pre-wrap;
}
</style>
