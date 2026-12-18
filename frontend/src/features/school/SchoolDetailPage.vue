<template>
  <div class="school-detail">
    <div class="school-detail__toolbar">
      <el-button link @click="goBack">← 返回择校</el-button>
      <span class="school-detail__crumb">
        {{ detail ? `${detail.name} · ${activeMajor?.majorName ?? ''}` : '院校专业详情' }}
      </span>
    </div>

    <AppAsyncState
      :loading="loading"
      :loading-rows="5"
      :error="errorText"
      :empty="!loading && !errorText && !detail"
      empty-title="院校不存在或未发布"
      empty-description="可能是数据已下线，或链接里的编号不对。"
      @retry="load"
    >
      <template #empty-actions>
        <el-button @click="goBack">回到择校列表</el-button>
      </template>

      <template v-if="detail">
        <AppSectionCard class="school-detail__hero">
          <div class="school-detail__hero-main">
            <div>
              <h1 class="school-detail__name">{{ detail.name }}</h1>
              <p class="school-detail__meta">
                {{ detail.province }}<template v-if="detail.city && detail.city !== detail.province"> · {{ detail.city }}</template>
                <template v-if="detail.schoolType"> · {{ detail.schoolType }}</template>
              </p>
            </div>
            <el-tag v-if="detail.level" effect="plain" class="school-detail__level">{{ detail.level }}</el-tag>
          </div>
          <p v-if="detail.intro" class="school-detail__intro">{{ detail.intro }}</p>
        </AppSectionCard>

        <el-tabs v-model="activeMajorId" class="school-detail__tabs" @tab-change="handleTabChange">
          <el-tab-pane
            v-for="major in detail.majors"
            :key="major.id"
            :name="String(major.id)"
            :label="`${major.majorName}（${DEGREE_LABEL[major.degreeType] ?? major.degreeType}）`"
          />
        </el-tabs>

        <p v-if="!detail.majors.length" class="school-detail__no-major">
          这所学校的计算机相关专业目录还没有录入。院校本身已收录，专业与近三年分数线由管理员按院校当年招生目录逐条补录，
          系统不会用估算值占位。
        </p>

        <div v-if="activeMajor" class="school-detail__grid">
          <AppSectionCard title="近三年招生与分数线" class="school-detail__stats">
            <el-table :data="activeMajor.admissionStats" size="small" border class="school-detail__table">
              <el-table-column prop="year" label="年份" width="70" />
              <el-table-column label="复试线" width="96">
                <template #default="{ row }">
                  <span v-if="row.retestLine !== null">
                    {{ row.retestLine }}
                    <em v-if="row.lineType === 'SCHOOL'" class="school-detail__muted">校线</em>
                  </span>
                  <span v-else class="school-detail__muted">
                    {{ row.lineType === 'NATIONAL' ? '按国家线' : '待核实' }}
                  </span>
                </template>
              </el-table-column>
              <el-table-column label="国家线" width="82">
                <template #default="{ row }">{{ dash(row.nationalLine) }}</template>
              </el-table-column>
              <el-table-column label="计划招生" width="88">
                <template #default="{ row }">{{ dash(row.plannedEnrollment) }}</template>
              </el-table-column>
              <el-table-column label="报考" width="70">
                <template #default="{ row }">{{ dash(row.applicants) }}</template>
              </el-table-column>
              <el-table-column label="录取" width="70">
                <template #default="{ row }">{{ dash(row.admitCount) }}</template>
              </el-table-column>
              <el-table-column label="报录比" width="82">
                <template #default="{ row }">{{ row.ratio === null ? '—' : `${row.ratio}:1` }}</template>
              </el-table-column>
              <el-table-column label="来源" min-width="96">
                <template #default="{ row }">
                  <a v-if="row.sourceUrl" :href="row.sourceUrl" target="_blank" rel="noreferrer">查看</a>
                  <span v-else class="school-detail__muted">待补充</span>
                </template>
              </el-table-column>
            </el-table>
            <p class="school-detail__note">
              「院系复试线」是学院公告的专业线；带「校线」角标的是学校门类基本线（学院可在此基础上上浮）；「按国家线」表示该院系按教育部 A 区工学国家线进复试（未单独划线）；「待核实」表示该校为自划线院校、院线尚未收录；「—」表示该项无数据，系统不会用 0 或估算值占位。
            </p>
          </AppSectionCard>

          <div class="school-detail__side">
            <AppSectionCard title="分数线趋势" description="院线与国家线，缺数据处断开">
              <TrendChart :points="trend" />
            </AppSectionCard>

            <AppSectionCard title="冲稳保评估" class="school-detail__evaluation">
              <div v-if="evaluation" class="evaluation">
                <div class="evaluation__head">
                  <span class="evaluation__badge" :class="badgeClass">{{ evaluation.level ?? '待评估' }}</span>
                  <span class="evaluation__hint">
                    {{ evaluation.level ? EVALUATION_META[evaluation.level].hint : '完成一次模考后才能评估' }}
                  </span>
                </div>
                <ul class="evaluation__list">
                  <li v-for="reason in evaluation.reasons" :key="reason">{{ reason }}</li>
                </ul>
                <ul v-if="evaluation.risks.length" class="evaluation__risks">
                  <li v-for="risk in evaluation.risks" :key="risk">{{ risk }}</li>
                </ul>
                <p class="evaluation__basis">{{ evaluation.basis }}</p>
              </div>
              <p v-else class="school-detail__muted">评估加载中…</p>
            </AppSectionCard>
          </div>
        </div>
      </template>
    </AppAsyncState>
  </div>
</template>

<script setup lang="ts">
/**
 * 院校专业详情（deepLink SCHOOL 落点 /report/schools/:id）。
 *
 * 路由参数既可能是 schoolMajorId（deepLink 约定），也可能是 schoolId（列表页跳转），
 * 这里先按专业查，查不到再按院校查并落到第一个专业——两条入口都能用，不用改甲的路由。
 */
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppSectionCard from '../../shared/components/AppSectionCard.vue'
import AppAsyncState from '../../shared/components/AppAsyncState.vue'
import { ApiError } from '../../shared/api/request'
import TrendChart from './components/TrendChart.vue'
import { getMajorEvaluation, getMajorTrend, getSchoolDetail, getSchoolMajor } from './api/school.api'
import {
  DEGREE_LABEL,
  EVALUATION_META,
  dash,
  type SchoolDetail,
  type SchoolEvaluation,
  type SchoolMajor,
  type TrendPoint,
} from './types'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const errorText = ref('')
const detail = ref<SchoolDetail | null>(null)
const activeMajorId = ref('')
const trend = ref<TrendPoint[]>([])
const evaluation = ref<SchoolEvaluation | null>(null)

const activeMajor = computed<SchoolMajor | null>(
  () => detail.value?.majors.find((major) => String(major.id) === activeMajorId.value) ?? null,
)

const badgeClass = computed(() => {
  const level = evaluation.value?.level
  return level ? `evaluation__badge--${EVALUATION_META[level].tone}` : 'evaluation__badge--unknown'
})

async function load(): Promise<void> {
  // 两种入口：列表进来带 schoolId（院校维度），站内通知/深链进来带 schoolMajorId（专业维度）。
  // 只按一个 id 猜另一个会串校（school.id 与 school_major.id 各自从 1 开始），所以入口要分开。
  const schoolIdParam = Number(route.params.schoolId)
  const majorIdParam = Number(route.params.schoolMajorId)
  const bySchool = Number.isFinite(schoolIdParam) && schoolIdParam > 0

  if (!bySchool && (!Number.isFinite(majorIdParam) || majorIdParam <= 0)) {
    errorText.value = '链接里的院校编号不合法'
    return
  }
  loading.value = true
  errorText.value = ''
  try {
    let schoolId: number
    let preferredMajorId: number | null = null
    if (bySchool) {
      schoolId = schoolIdParam
    } else {
      const major = await getSchoolMajor(majorIdParam)
      schoolId = major.schoolId
      preferredMajorId = major.id
    }
    const data = await getSchoolDetail(schoolId)
    detail.value = data
    const target = data.majors.find((m) => m.id === preferredMajorId) ?? data.majors[0]
    activeMajorId.value = target ? String(target.id) : ''
    if (target) {
      await loadMajorPanels(target.id)
    }
  } catch (error) {
    detail.value = null
    errorText.value = error instanceof ApiError ? error.message : '详情加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

async function loadMajorPanels(schoolMajorId: number): Promise<void> {
  try {
    const [points, result] = await Promise.all([
      getMajorTrend(schoolMajorId),
      getMajorEvaluation(schoolMajorId),
    ])
    trend.value = points
    evaluation.value = result
  } catch {
    trend.value = []
    evaluation.value = null
  }
}

function handleTabChange(name: string | number): void {
  const next = Number(name)
  if (!Number.isFinite(next)) return
  loadMajorPanels(next)
}

function goBack(): void {
  if (window.history.length > 1) {
    router.back()
    return
  }
  router.push('/report')
}

onMounted(load)
</script>

<style scoped>
.school-detail {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.school-detail__toolbar {
  display: flex;
  align-items: center;
  gap: var(--app-space-3);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.school-detail__crumb {
  color: var(--app-color-text-muted);
}

.school-detail__hero {
  padding: var(--app-space-6) var(--app-space-8);
}

.school-detail__no-major {
  padding: var(--app-space-6);
  border: var(--app-border-width) dashed var(--app-color-border);
  border-radius: var(--app-radius-md);
  font-size: var(--app-font-size-sm);
  line-height: 1.9;
  color: var(--app-color-text-muted);
}

.school-detail__hero-main {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--app-space-4);
}

.school-detail__name {
  font-size: var(--app-font-size-xl);
  font-weight: 600;
  color: var(--app-color-text);
  line-height: var(--app-line-height-tight);
}

.school-detail__meta {
  margin-top: var(--app-space-2);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.school-detail__level {
  --el-tag-border-color: #cfe3c6;
  --el-tag-text-color: var(--app-color-primary-strong);
  --el-tag-bg-color: #f4f9f1;
}

.school-detail__intro {
  margin-top: var(--app-space-3);
  font-size: var(--app-font-size-sm);
  color: var(--app-color-text-secondary);
  line-height: var(--app-line-height-base);
}

.school-detail__tabs {
  --el-color-primary: var(--app-color-primary);
  margin-top: calc(-1 * var(--app-space-2));
}

.school-detail__grid {
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(300px, 1fr);
  gap: var(--app-space-4);
  align-items: start;
}

.school-detail__stats {
  padding: var(--app-space-4) var(--app-space-6);
}

.school-detail__table {
  --el-table-border-color: var(--app-color-border);
  --el-table-header-bg-color: var(--app-color-surface-soft);
  --el-table-header-text-color: var(--app-color-text-secondary);
}

.school-detail__note {
  margin-top: var(--app-space-3);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.school-detail__side {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}

.school-detail__side :deep(.app-section-card) {
  padding: var(--app-space-4) var(--app-space-6);
}

.school-detail__muted {
  color: var(--app-color-text-muted);
  font-size: var(--app-font-size-xs);
}

.evaluation {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
}

.evaluation__head {
  display: flex;
  align-items: center;
  gap: var(--app-space-3);
}

.evaluation__badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: var(--app-radius-md);
  font-size: var(--app-font-size-lg);
  font-weight: 600;
  letter-spacing: 2px;
}

.evaluation__badge--rush {
  color: #8d5a5a;
  background: #f7ecec;
}

.evaluation__badge--steady {
  color: #7a6636;
  background: #f7f1e4;
}

.evaluation__badge--safe {
  color: var(--app-color-primary-strong);
  background: #edf6e8;
}

.evaluation__badge--unknown {
  color: var(--app-color-text-muted);
  background: var(--app-color-surface-soft);
  font-size: var(--app-font-size-xs);
  letter-spacing: 0;
}

.evaluation__hint {
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

.evaluation__list,
.evaluation__risks {
  margin: 0;
  padding-left: var(--app-space-4);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-secondary);
  line-height: 1.9;
}

.evaluation__risks {
  color: #8d6a4f;
}

.evaluation__basis {
  padding-top: var(--app-space-2);
  border-top: 1px dashed var(--app-color-border);
  font-size: var(--app-font-size-xs);
  color: var(--app-color-text-muted);
}

@media (max-width: 1024px) {
  .school-detail__grid {
    grid-template-columns: 1fr;
  }
}
</style>
