<template>
  <el-tooltip :disabled="allowed" content="无操作权限" placement="top">
    <span class="app-permission-button">
      <el-button
        v-bind="$attrs"
        :type="type"
        :size="size"
        :disabled="disabled || !allowed"
        :loading="loading"
      >
        <slot />
      </el-button>
    </span>
  </el-tooltip>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { usePermission } from '../utils/permission'

defineOptions({ inheritAttrs: false })

const props = withDefaults(
  defineProps<{
    /** 单个权限码，或权限码数组 */
    permission: string | readonly string[]
    /** 数组时是否要求全部拥有，默认任一即可 */
    matchAll?: boolean
    type?: 'default' | 'primary' | 'success' | 'warning' | 'info' | 'danger' | 'text'
    size?: 'large' | 'default' | 'small'
    disabled?: boolean
    loading?: boolean
  }>(),
  { matchAll: false, type: 'default', size: 'default', disabled: false, loading: false },
)

const { hasPermission, hasAnyPermission } = usePermission()

const allowed = computed(() => {
  const codes = Array.isArray(props.permission) ? props.permission : [props.permission]
  if (codes.length === 0) return true
  return props.matchAll ? codes.every((code) => hasPermission(code)) : hasAnyPermission(codes)
})
</script>

<style scoped>
.app-permission-button {
  display: inline-flex;
}
</style>
