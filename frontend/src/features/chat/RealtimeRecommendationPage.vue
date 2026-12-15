<template>
  <div class="recommendation-page" data-persona-avoid>
    <AppPageHeader
      title="学习推荐"
      description="结合实时学习画像、近期提问、错题和知识点掌握度，给出当前最值得完成的一步。"
      size="lg"
    >
      <template #actions>
        <el-button size="small" @click="goToChat">去 AI 答疑</el-button>
        <el-button
          size="small"
          type="primary"
          plain
          :loading="coachPhase === 'LOADING'"
          @click="refresh"
        >
          刷新画像
        </el-button>
      </template>
    </AppPageHeader>

    <section class="recommendation-page__body">
      <ChatCoachRail standalone />
    </section>
  </div>
</template>

<script setup lang="ts">
import { onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getChatPort } from '../../app/stores/chat'
import AppPageHeader from '../../shared/components/AppPageHeader.vue'
import ChatCoachRail from './components/ChatCoachRail.vue'
import {
  attachCoachRealtime,
  coachPhase,
  loadRealtimeCoach,
} from './chatCoach'

const router = useRouter()

onMounted(async () => {
  attachCoachRealtime(getChatPort())
  await loadRealtimeCoach()
})

async function refresh(): Promise<void> {
  await loadRealtimeCoach()
}

function goToChat(): void {
  void router.push('/chat')
}
</script>

<style scoped>
.recommendation-page {
  min-height: 100%;
  padding-bottom: 24px;
}

.recommendation-page__body {
  min-width: 0;
}
</style>
