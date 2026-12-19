<template>
  <div class="today-sections">
    <!-- 考试倒计时 -->
    <AppSectionCard title="考试倒计时">
      <p v-if="degraded('countdown')" class="today-sections__degraded">倒计时暂时未加载</p>
      <template v-else-if="overview?.countdown">
        <div class="today-sections__countdown">
          <strong>{{ overview.countdown.daysUntilExam ?? '—' }}</strong>
          <span>天后考试 · {{ overview.countdown.examDate || '日期待定' }}</span>
        </div>
        <p v-if="overview.countdown.nearestMilestone" class="today-sections__muted">
          最近节点：{{ overview.countdown.nearestMilestone.title }}（
          {{ overview.countdown.nearestMilestone.daysLeft }} 天）
        </p>
      </template>
      <p v-else class="today-sections__muted">暂无考试倒计时</p>
    </AppSectionCard>

    <!-- 数字人问候：只展示 greeting/mode，不做问候算法、不拼跳转 -->
    <!-- [精读] 所属任务：AI 数字人（外部接入点：今日页“今日寄语”卡片）。数据来自 TodayOverviewService.safePersona 复用 PersonaOverviewService；persona 为 null 说明 degraded 含 "persona"，只显示占位不阻塞今日页；mood/speak 当前模板未展示。 -->
    <AppSectionCard title="今日寄语">
      <p v-if="degraded('persona')" class="today-sections__degraded">寄语暂时未加载</p>
      <template v-else-if="overview?.persona">
        <p class="today-sections__greeting">{{ overview.persona.greeting }}</p>
        <AppStatusTag type="info">{{ overview.persona.mode }}</AppStatusTag>
      </template>
      <p v-else class="today-sections__muted">暂无今日寄语</p>
    </AppSectionCard>

    <!-- 今日任务 -->
    <AppSectionCard title="今日任务">
      <p v-if="degraded('todayPlan')" class="today-sections__degraded">今日任务暂时未加载</p>
      <template v-else-if="overview?.todayPlan">
        <p class="today-sections__muted">
          完成 {{ overview.todayPlan.summary.completedTasks }} /
          {{ overview.todayPlan.summary.totalTasks }} · 连续 {{ overview.todayPlan.summary.streakDays }} 天
        </p>
        <ul class="today-sections__list">
          <li v-for="task in overview.todayPlan.tasks" :key="task.id" class="today-sections__row">
            <div class="today-sections__row-main">
              <span>{{ task.title }}</span>
              <span class="today-sections__muted">
                {{ task.subject }} · {{ task.estimatedMinutes }} 分钟 · {{ taskStatusLabel(task.status) }}
                <span v-if="task.overdue" class="today-sections__overdue">已逾期</span>
              </span>
            </div>
            <el-button size="small" :disabled="!task.deepLink" @click="navigate(task.deepLink)">前往</el-button>
          </li>
        </ul>
      </template>
      <p v-else class="today-sections__muted">今天还没有学习任务</p>
    </AppSectionCard>

    <!-- 薄弱知识点 -->
    <AppSectionCard title="薄弱知识点">
      <p v-if="degraded('weakKnowledgePoints')" class="today-sections__degraded">薄弱点暂时未加载</p>
      <ul v-else-if="overview?.weakKnowledgePoints.length" class="today-sections__list">
        <li
          v-for="item in overview.weakKnowledgePoints"
          :key="item.knowledgePointId"
          class="today-sections__row"
        >
          <div class="today-sections__row-main">
            <span>{{ item.name }}</span>
            <span class="today-sections__muted">
              {{ item.subject }} · 掌握度 {{ percent(item.masteryScore) }} · {{ item.weaknessLabel }}
            </span>
          </div>
          <el-button size="small" :disabled="!item.deepLink" @click="navigate(item.deepLink)">去学习</el-button>
        </li>
      </ul>
      <p v-else class="today-sections__muted">暂无薄弱知识点</p>
    </AppSectionCard>

    <!-- 待复习错题 -->
    <AppSectionCard title="待复习错题">
      <p v-if="degraded('reviewQuestions')" class="today-sections__degraded">错题暂时未加载</p>
      <ul v-else-if="overview?.reviewQuestions.length" class="today-sections__list">
        <li v-for="item in overview.reviewQuestions" :key="item.questionId" class="today-sections__row">
          <div class="today-sections__row-main">
            <span>{{ item.stemPreview }}</span>
            <span class="today-sections__muted">{{ difficultyLabel(item.difficulty) }}</span>
          </div>
          <el-button size="small" :disabled="!item.deepLink" @click="navigate(item.deepLink)">重做</el-button>
        </li>
      </ul>
      <p v-else class="today-sections__muted">暂无待复习错题</p>
    </AppSectionCard>

    <!-- 推荐 -->
    <AppSectionCard title="为你推荐">
      <p v-if="degraded('recommendations')" class="today-sections__degraded">推荐暂时未加载</p>
      <ul v-else-if="overview?.recommendations.length" class="today-sections__list">
        <li v-for="item in overview.recommendations" :key="item.id" class="today-sections__row">
          <div class="today-sections__row-main">
            <span>{{ item.title }}</span>
            <span class="today-sections__muted">{{ item.reason }} · {{ percent(item.score) }}</span>
          </div>
          <el-button size="small" :disabled="!item.deepLink" @click="navigate(item.deepLink)">查看</el-button>
        </li>
      </ul>
      <p v-else class="today-sections__muted">暂无推荐</p>
    </AppSectionCard>

    <!-- 最近答疑 -->
    <AppSectionCard title="最近答疑">
      <p v-if="degraded('recentChat')" class="today-sections__degraded">最近答疑暂时未加载</p>
      <template v-else-if="overview?.recentChat">
        <p class="today-sections__muted">{{ overview.recentChat.lastMessagePreview }}</p>
        <el-button
          size="small"
          :disabled="!overview.recentChat.deepLink"
          @click="navigate(overview.recentChat.deepLink)"
        >
          继续答疑
        </el-button>
      </template>
      <p v-else class="today-sections__muted">暂无最近答疑</p>
    </AppSectionCard>

    <!-- 通知 -->
    <AppSectionCard title="考研资讯">
      <p v-if="degraded('notices')" class="today-sections__degraded">资讯暂时未加载</p>
      <ul v-else-if="overview?.notices.length" class="today-sections__list">
        <li v-for="item in overview.notices" :key="item.id" class="today-sections__row">
          <div class="today-sections__row-main">
            <span>{{ item.title }}</span>
            <span class="today-sections__muted">{{ item.date }} · {{ item.daysLeft }} 天</span>
          </div>
        </li>
      </ul>
      <p v-else class="today-sections__muted">暂无资讯</p>
    </AppSectionCard>
  </div>
</template>

<script setup lang="ts">
import AppSectionCard from '../../../shared/components/AppSectionCard.vue'
import AppStatusTag from '../../../shared/components/AppStatusTag.vue'
import type { DeepLink, TodayOverview } from '../types'
import { difficultyLabel, isDegraded, percent, taskStatusLabel } from '../utils'

const props = defineProps<{ overview: TodayOverview | null }>()

/** 跳转交父页面用 resolveDeepLink 统一校验，本组件不拼路径、不直接操作 router */
const emit = defineEmits<{ navigate: [link: DeepLink] }>()

function navigate(link: DeepLink | null | undefined): void {
  if (link) emit('navigate', link)
}

function degraded(field: keyof TodayOverview): boolean {
  return isDegraded(props.overview, field)
}
</script>

<style scoped>
.today-sections {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: var(--app-space-4);
}
.today-sections__countdown {
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.today-sections__countdown strong {
  font-size: 28px;
  color: var(--app-color-primary-strong);
}
.today-sections__greeting {
  margin: 0 0 8px;
  color: var(--app-color-text);
}
.today-sections__list {
  margin: 8px 0 0;
  padding: 0;
  list-style: none;
}
.today-sections__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 0;
  border-bottom: 1px solid var(--app-color-border);
}
.today-sections__row:last-child {
  border-bottom: 0;
}
.today-sections__row-main {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 2px;
}
.today-sections__muted {
  color: var(--app-color-text-muted);
  font-size: 12px;
}
.today-sections__degraded {
  color: var(--app-color-warning, #b8860b);
  font-size: 13px;
}
.today-sections__overdue {
  margin-left: 6px;
  color: var(--app-color-danger, #c0392b);
}

@media (max-width: 480px) {
  .today-sections {
    grid-template-columns: minmax(0, 1fr);
  }

  .today-sections__row {
    align-items: stretch;
    flex-direction: column;
  }

  .today-sections__row :deep(.el-button) {
    align-self: flex-start;
    min-height: 44px;
  }
}
</style>
