<script setup lang="ts">
import { computed } from 'vue'
import StatusBadge from './StatusBadge.vue'

const props = defineProps<{
  kind: 'audit' | 'publication'
  status: number
}>()

const auditOptions = [
  { label: '草稿', tone: 'neutral' },
  { label: '待审核', tone: 'pending' },
  { label: '已通过', tone: 'good' },
  { label: '已驳回', tone: 'bad' },
] as const

const badge = computed<{ label: string; tone: 'neutral' | 'pending' | 'good' | 'bad' }>(() => {
  if (props.kind === 'publication') {
    return props.status === 1 ? { label: '已上架', tone: 'good' } : { label: '未上架', tone: 'neutral' }
  }
  return auditOptions[props.status] ?? { label: '未知状态', tone: 'neutral' }
})
</script>

<template>
  <StatusBadge :tone="badge.tone">{{ badge.label }}</StatusBadge>
</template>
