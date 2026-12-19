<script setup lang="ts">
import type { MenuNode } from '../../admin/api/admin.types'

defineOptions({ name: 'DynamicMenuItems' })

defineProps<{
  items: MenuNode[]
  variant?: 'student' | 'admin'
}>()

defineEmits<{
  select: [item: MenuNode]
}>()
</script>

<template>
  <template v-for="item in items" :key="item.id">
    <el-sub-menu
      v-if="item.menuType === 'GROUP'"
      :index="`group-${item.id}`"
    >
      <template #title>
        <span v-if="variant !== 'admin'" class="dynamic-menu__dot" aria-hidden="true"></span>
        <span>{{ item.title }}</span>
      </template>
      <DynamicMenuItems
        :items="item.children"
        :variant="variant"
        @select="$emit('select', $event)"
      />
    </el-sub-menu>

    <el-menu-item
      v-else-if="item.path"
      :index="item.path"
      :class="{ 'dynamic-menu__admin-entry': item.component === 'admin-entry' }"
      @click="$emit('select', item)"
    >
      <span v-if="variant !== 'admin'" class="dynamic-menu__dot" aria-hidden="true"></span>
      <template #title>
        <span>{{ item.title }}</span>
      </template>
    </el-menu-item>
  </template>
</template>

<style scoped>
.dynamic-menu__dot {
  width: 6px;
  height: 6px;
  margin-right: 10px;
  border-radius: 50%;
  background: currentColor;
  opacity: 0.55;
}
</style>
