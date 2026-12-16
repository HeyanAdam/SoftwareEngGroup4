<template>
  <div class="school-list">
    <AppPageHeader
      title="择校"
      description="按省份、层次、专业和分数线筛选院校；冲稳保是规则评估，不是上岸概率。"
    />

    <AppSectionCard class="school-list__filters">
      <div class="school-list__filter-row">
        <el-input
          v-model="filters.keyword"
          class="school-list__keyword"
          placeholder="搜索院校名称，如 电子科技大学"
          clearable
          @keyup.enter="search(1)"
        >
          <template #prefix>
            <span class="school-list__search-icon">⌕</span>
          </template>
        </el-input>

        <el-select v-model="filters.province" class="school-list__select" placeholder="省份" clearable>
          <el-option v-for="p in PROVINCES" :key="p" :label="p" :value="p" />
        </el-select>

        <el-select v-model="filters.level" class="school-list__select" placeholder="层次" clearable>
          <el-option label="985" value="985" />
          <el-option label="211" value="211" />
          <el-option label="双一流" value="双一流" />
        </el-select>

        <el-select
          v-model="filters.majorName"
          class="school-list__select school-list__select--major"
          placeholder="专业"
          clearable
        >
          <el-option-group label="学硕">
            <el-option label="计算机科学与技术" value="计算机科学与技术" />
            <el-option label="软件工程" value="软件工程" />
            <el-option label="网络空间安全" value="网络空间安全" />
          </el-option-group>
          <el-option-group label="专硕">
            <el-option label="计算机技术" value="计算机技术" />
            <el-option label="人工智能" value="人工智能" />
            <el-option label="网络与信息安全" value="网络与信息安全" />
          </el-option-group>
        </el-select>

        <el-input
          v-model.number="filters.minScore"
          class="school-list__score"
          placeholder="院线 ≥"
          type="number"
          :min="0"
          :max="500"
        />

        <el-button type="primary" :loading="loading" @click="search(1)">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>
      <p class="school-list__hint">
        有院线的院校显示「最低院线」并附官方来源；只到门类线的显示「学校校线」；非自划线院校按国家线参考；自划线院校未收录院线时写「待核实」，不编造数值。
      </p>
    </AppSectionCard>

    <AppAsyncState
      class="school-list__state"
      :loading="loading"
      :loading-rows="4"
      :error="errorText"
      :empty="!loading && !errorText && schools.length === 0"
      empty-title="没有符合条件的院校"
      empty-description="换个关键词或放宽筛选条件试试；也可以先清空筛选看全部院校。"
      @retry="search(page)"
    >
      <template #empty-actions>
        <el-button @click="reset">清空筛选</el-button>
      </template>

      <div class="school-list__grid">
        <article
          v-for="school in schools"
          :key="school.id"
          class="school-card"
          :class="{ 'school-card--selected': selectedIds.includes(school.id) }"
        >
          <header class="school-card__head">
            <div>
              <h2 class="school-card__name">{{ school.name }}</h2>
              <p class="school-card__meta">
                {{ school.province }}<template v-if="school.city && school.city !== school.province"> · {{ school.city }}</template>
              </p>
            </div>
            <el-tag v-if="school.level" size="small" effect="plain" class="school-card__level">
              {{ school.level }}
            </el-tag>
          </header>

          <p class="school-card__majors">{{ school.majorNames.join(' · ') || '专业待补充' }}</p>

          <div class="school-card__line">
            <span class="school-card__line-label">
              {{ lineLabel(school) }}
            </span>
            <strong class="school-card__line-value">
              {{ lineValue(school) }}
            </strong>
          </div>
          <p v-if="lineNote(school)" class="school-card__line-note">
            {{ lineNote(school) }}
          </p>

          <footer class="school-card__foot">
            <el-button link type="primary" @click="openDetail(school)">查看详情 →</el-button>
            <el-checkbox
              :model-value="selectedIds.includes(school.id)"
              :disabled="!selectedIds.includes(school.id) && selectedIds.length >= 6"
              @change="toggleCompare(school.id)"
            >
              加入对比
            </el-checkbox>
          </footer>
        </article>
      </div>

      <div v-if="total > pageSize" class="school-list__pager">
        <el-pagination
          layout="prev, pager, next"
          :current-page="page"
          :page-size="pageSize"
          :total="total"
          background
          @current-change="search"
        />
      </div>
    </AppAsyncState>

    <div v-if="selectedIds.length" class="compare-bar">
      <span class="compare-bar__text">已选 {{ selectedIds.length }} 所院校（同一专业对比）</span>
      <div class="compare-bar__actions">
        <el-button size="small" @click="selectedIds = []">清空</el-button>
        <el-button size="small" type="primary" :loading="comparing" @click="openCompare">
          开始对比
        </el-button>
      </div>
    </div>

    <el-drawer v-model="compareOpen" title="多校对比" size="72%">
      <p class="compare__caption">
        同专业横向对比，缺数据展示「—」；数据来源见每列底部链接，没有来源的分数线不会写入系统。
      </p>
      <el-table v-loading="comparing" :data="compareColumns" border class="compare__table">
        <el-table-column prop="schoolName" label="院校" min-width="150" fixed />
        <el-table-column prop="majorName" label="专业" min-width="140" />
        <el-table-column label="年份" width="80">
          <template #default="{ row }">{{ row.latestYear ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="复试线" width="110">
          <template #default="{ row }">
            <template v-if="row.retestLine !== null">
              {{ dash(row.retestLine) }}
              <em v-if="row.lineType === 'SCHOOL'" class="compare__hint">校线</em>
            </template>
            <span v-else-if="row.lineType === 'NATIONAL'" class="compare__hint">按国家线</span>
            <span v-else class="compare__hint">待核实</span>
          </template>
        </el-table-column>
        <el-table-column label="国家线" width="90">
          <template #default="{ row }">{{ dash(row.nationalLine) }}</template>
        </el-table-column>
        <el-table-column label="计划招生" width="95">
          <template #default="{ row }">{{ dash(row.plannedEnrollment) }}</template>
        </el-table-column>
        <el-table-column label="报录比" width="90">
          <template #default="{ row }">{{ row.ratio === null ? '—' : `${row.ratio}:1` }}</template>
        </el-table-column>
        <el-table-column label="来源" min-width="160">
          <template #default="{ row }">
            <a v-if="row.sourceUrl" :href="row.sourceUrl" target="_blank" rel="noreferrer">查看来源</a>
            <span v-else>待补充</span>
          </template>
        </el-table-column>
      </el-table>
      <p class="compare__footnote">依据近三年分数线的规则评估，不代表真实上岸概率。</p>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import { ApiError } from '../../shared/api/request'
import { compareSchools, getSchoolDetail, listSchools } from './api/school.api'
import { dash, type MajorCompare, type SchoolSummary } from './types'

const PROVINCES = [
  '北京', '上海', '天津', '重庆', '四川', '陕西', '湖北', '湖南',
  '江苏', '浙江', '广东', '山东', '福建', '辽宁', '吉林', '黑龙江', '甘肃',
]

const router = useRouter()
const filters = reactive({
  keyword: '',
  province: '',
  level: '',
  majorName: '',
  minScore: null as number | null,
})
const schools = ref<SchoolSummary[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 12
const loading = ref(false)
const errorText = ref('')

const selectedIds = ref<number[]>([])
const compareOpen = ref(false)
const comparing = ref(false)
const compareColumns = ref<MajorCompare[]>([])

async function search(nextPage = 1): Promise<void> {
  page.value = nextPage
  loading.value = true
  errorText.value = ''
  try {
    const result = await listSchools({
      keyword: filters.keyword,
      province: filters.province,
      level: filters.level,
      majorName: filters.majorName,
      minScore: Number.isFinite(filters.minScore) ? filters.minScore : null,
      page: nextPage,
      size: pageSize,
    })
    schools.value = result.items
    total.value = result.total
  } catch (error) {
    errorText.value = error instanceof ApiError ? error.message : '院校列表加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

function reset(): void {
  filters.keyword = ''
  filters.province = ''
  filters.level = ''
  filters.majorName = ''
  filters.minScore = null
  search(1)
}

function lineLabel(school: SchoolSummary): string {
  const year = school.latestYear ? `${school.latestYear} 年` : ''
  if (school.lineType === 'RETEST') {
    return `${year}最低院线`
  }
  if (school.lineType === 'SCHOOL') {
    return `${year}学校校线`
  }
  if (school.lineType === 'NATIONAL') {
    return `${year}国家线`
  }
  return '院线'
}

function lineValue(school: SchoolSummary): string {
  if (school.minRetestLine !== null) {
    return `${school.minRetestLine} 分`
  }
  if (school.lineType === 'NATIONAL' && school.nationalLine !== null) {
    return `${school.nationalLine} 分`
  }
  return '待核实'
}

/** 985 基本都是自划线院校，院线通常远高于国家线；没收录到就如实写「待核实」，
 *  不能拿国家线冒充院线，否则会出现「南京大学 264 分」这种明显不对的展示。 */
function lineNote(school: SchoolSummary): string {
  if (school.lineType === 'RETEST') {
    return school.majorNames.length > 1
      ? `该校 ${school.majorNames.length} 个专业中的最低一条，单专业线见详情`
      : ''
  }
  if (school.lineType === 'SCHOOL') {
    return '这是学校门类线，学院实际复试线通常更高'
  }
  if (school.lineType === 'NATIONAL') {
    return '该校按国家线进复试，暂无单独院线'
  }
  return school.level === '985' ? '自划线院校院线暂未收录' : '暂未收录该院院线'
}

function toggleCompare(schoolId: number): void {
  const index = selectedIds.value.indexOf(schoolId)
  if (index >= 0) {
    selectedIds.value.splice(index, 1)
    return
  }
  if (selectedIds.value.length >= 6) {
    ElMessage.warning('一次最多对比 6 所院校')
    return
  }
  selectedIds.value.push(schoolId)
}

/** 跳转到院校详情：走院校维度路由，避免 schoolId 被当成 schoolMajorId 串到别的学校 */
function openDetail(school: SchoolSummary): void {
  router.push({ name: 'ReportSchool', params: { schoolId: String(school.id) } })
}

/** 对比前列取「计算机科学与技术 081200」，保证是同一专业横向比 */
async function openCompare(): Promise<void> {
  comparing.value = true
  compareOpen.value = true
  try {
    const details = await Promise.all(selectedIds.value.map((id) => getSchoolDetail(id)))
    const majorIds = details
      .map((detail) => detail.majors.find((m) => m.majorCode === '081200') ?? detail.majors[0])
      .filter((major) => Boolean(major))
      .map((major) => major.id)
    if (majorIds.length === 0) {
      ElMessage.warning('选中的院校还没有专业数据')
      compareColumns.value = []
      return
    }
    compareColumns.value = await compareSchools(majorIds)
  } catch (error) {
    compareColumns.value = []
    ElMessage.error(error instanceof ApiError ? error.message : '对比数据加载失败')
  } finally {
    comparing.value = false
  }
}

onMounted(() => search(1))
</script>

<style scoped>
.school-list {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  padding-bottom: 72px;
}

.school-list__filters {
  padding: var(--app-space-4) var(--app-space-6);
}

.school-list__filter-row {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-3);
  align-items: center;
}

.school-list__keyword {
  flex: 1 1 240px;
  min-width: 220px;
}

.school-list__select {
  width: 130px;
}

/* 专业名较长（网络与信息安全 / 计算机科学与技术），单独放宽，避免选中后被截断成「计算机科学…」 */
.school-list__select--major {
  width: 186px;
}

.school-list__score {
  width: 110px;
}

.school-list__search-icon {
  color: var(--app-color-text-muted);
}

.school-list__hint {
  margin-top: var(--app-space-3);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.school-list__grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: var(--app-space-4);
}

.school-card {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  padding: var(--app-space-4) var(--app-space-6);
  border: var(--app-border-width) solid var(--app-color-border);
  border-radius: var(--app-radius-lg);
  background: var(--app-gradient-surface);
  box-shadow: var(--app-shadow-card);
  transition: box-shadow var(--app-motion-base) var(--app-ease-standard),
    border-color var(--app-motion-fast) var(--app-ease-standard);
}

.school-card:hover {
  border-color: #cde3c2;
  box-shadow: var(--app-shadow-card-hover);
}

.school-card--selected {
  border-color: var(--app-color-primary);
  background: var(--app-color-surface-soft);
}

.school-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--app-space-3);
}

.school-card__name {
  font-size: var(--app-font-size-md);
  font-weight: 600;
  color: var(--app-color-text);
}

.school-card__meta {
  margin-top: 2px;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.school-card__level {
  flex: none;
  --el-tag-border-color: #cfe3c6;
  --el-tag-text-color: var(--app-color-primary-strong);
  --el-tag-bg-color: #f4f9f1;
}

.school-card__majors {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-secondary);
  line-height: var(--app-line-height-base);
}

.school-card__line {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding: var(--app-space-2) var(--app-space-3);
  border-radius: var(--app-radius-sm);
  background: var(--app-color-surface-soft);
}

.school-card__line-label {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.school-card__line-note {
  margin: var(--app-space-1) 0 0;
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.school-card__line-value {
  font-size: var(--app-font-size-sm);
  color: var(--app-color-primary-strong);
}

.school-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: auto;
}

.school-list__pager {
  display: flex;
  justify-content: center;
  margin-top: var(--app-space-6);
}

.compare-bar {
  position: sticky;
  bottom: var(--app-space-4);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-4);
  margin-top: var(--app-space-2);
  padding: var(--app-space-3) var(--app-space-6);
  border: var(--app-border-width) solid #d5e7cc;
  border-radius: var(--app-radius-pill);
  background: #fff;
  box-shadow: var(--app-shadow-popover);
}

.compare-bar__text {
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);
}

.compare-bar__actions {
  display: flex;
  gap: var(--app-space-2);
}

.compare__caption {
  margin-bottom: var(--app-space-3);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.compare__footnote {
  margin-top: var(--app-space-4);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.compare__hint {
  margin-left: 2px;
  font-size: var(--app-font-size-xs);
  font-style: normal;
  color: var(--app-color-text-muted);
}

@media (max-width: 640px) {
  .school-list__select,
  .school-list__score {
    width: 100%;
  }
}
</style>
