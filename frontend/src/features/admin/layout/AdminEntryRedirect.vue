<script setup lang="ts">
/**
 * /admin 入口页：进入后台时按「当前账号真正有权限的后台菜单」决定落地页。
 *
 * <p>此前 /admin 写死重定向到 /admin/dashboard，而该页要求 admin:user:list，
 * 只有系统管理员能通过。被授予 kb:view 这类后台权限的普通角色会在守卫处被拦下，
 * 表现就是「入口点进去还是 403」。这里改成按 /menus/my?scope=ADMIN 的第一条菜单跳转。</p>
 */
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { fetchCurrentAdminMenus } from '../../system/api/menu.api'
import type { MenuNode } from '../api/admin.types'

const router = useRouter()
const noMenu = ref(false)

/** 深度优先取第一条带 path 的叶子菜单，GROUP 先展开子节点 */
function firstMenuPath(items: MenuNode[]): string | null {
  for (const item of items) {
    if (item.menuType === 'GROUP') {
      const nested = firstMenuPath(item.children ?? [])
      if (nested) return nested
      continue
    }
    if (item.path) return item.path
  }
  return null
}

onMounted(async () => {
  try {
    const target = firstMenuPath(await fetchCurrentAdminMenus())
    if (target) {
      await router.replace(target)
      return
    }
    noMenu.value = true
  } catch {
    noMenu.value = true
  }
})
</script>

<template>
  <div class="admin-entry-redirect">
    <p v-if="!noMenu">正在进入后台…</p>
    <p v-else>当前账号还没有可用的后台页面，请联系管理员分配权限。</p>
  </div>
</template>

<style scoped>
.admin-entry-redirect {
  padding: 48px 32px;
  color: var(--el-text-color-regular);
  font-size: 14px;
}
</style>
