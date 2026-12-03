<template>
  <el-tag :type="tagType" :size="size" :effect="effect" :disable-transitions="true" round>
    <slot>{{ label }}</slot>
  </el-tag>
</template>

<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    /** 语义类型，禁止用颜色名传参 */
    type?: 'success' | 'warning' | 'danger' | 'info' | 'primary'
    label?: string
    size?: 'small' | 'default' | 'large'
    effect?: 'light' | 'dark' | 'plain'
  }>(),
  { type: 'info', label: '', size: 'small', effect: 'light' },
)

const tagType = computed(() => (props.type === 'primary' ? 'primary' : props.type))
</script>
