<template>
  <div class="placeholder-page">
    <div class="placeholder-page__mark" aria-hidden="true">研</div>
    <h2 class="placeholder-page__title">{{ title }}</h2>
    <p class="placeholder-page__hint">该页面正在建设中，入口与路由已就绪。</p>
    <p class="placeholder-page__badge">路由壳占位页</p>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

/**
 * 路由级占位组件：尚未交付的页面统一复用本组件，
 * 保证路由可解析、构建不引用不存在的路径。
 *
 * 放在 app/components 而不是某个 features 目录下，是因为它会被
 * 题库 / 做题 / 模考 / 复试 / 择校 等多个模块的落点共用，
 * 归属任何一个模块都会让其他模块产生跨目录依赖。
 * 标题取 route.meta.title，不写任何假数据。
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
