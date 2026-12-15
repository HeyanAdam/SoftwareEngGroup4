<template>
  <div class="placeholder-page">
    <div class="placeholder-page__mark" aria-hidden="true">研</div>
    <h2 class="placeholder-page__title">{{ title }}</h2>
    <p class="placeholder-page__hint">该页面正在建设中，入口与路由已就绪。</p>
    <p class="placeholder-page__badge">D1 路由壳占位页</p>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

/**
 * 统一占位组件：D1 路由壳阶段，未完成页面共用本组件，
 * 保证路由可解析、构建不引用不存在的路径。
 * 页面标题取 route.meta.title，不写任何假数据。
 */
const route = useRoute()
const title = computed(() => {
  const metaTitle = route.meta.title
  return typeof metaTitle === 'string' && metaTitle ? metaTitle : '页面建设中'
})
</script>

<style scoped>
.placeholder-page {
  display: flex;
  min-height: 60vh;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  text-align: center;
}

.placeholder-page__mark {
  display: grid;
  width: 64px;
  height: 64px;
  place-items: center;
  border-radius: 18px;
  color: #fff;
  font-size: 24px;
  font-weight: 700;
  background: var(--app-gradient-brand, linear-gradient(145deg, #6fa96f, #44704a));
}

.placeholder-page__title {
  margin: 4px 0 0;
  font-size: 20px;
  font-weight: 650;
  color: var(--app-color-text, #1f2d24);
}

.placeholder-page__hint {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--app-color-text-muted, #6b7d72);
}

.placeholder-page__badge {
  margin: 8px 0 0;
  padding: 3px 10px;
  border: 1px solid var(--app-color-border, #e3e9e4);
  border-radius: 999px;
  font-size: 11px;
  letter-spacing: 0.04em;
  color: var(--app-color-text-muted, #6b7d72);
}
</style>
