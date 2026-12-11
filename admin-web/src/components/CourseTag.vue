<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{
  kind: 'audit' | 'publication'
  status: number
}>()

const auditOptions = [
  { label: '草稿', tone: 'neutral' },
  { label: '待审核', tone: 'pending' },
  { label: '已通过', tone: 'good' },
  { label: '已驳回', tone: 'bad' },
]

const badge = computed(() => {
  if (props.kind === 'publication') {
    return props.status === 1 ? { label: '已上架', tone: 'good' } : { label: '未上架', tone: 'neutral' }
  }
  return auditOptions[props.status] ?? { label: '未知状态', tone: 'neutral' }
})
</script>

<template>
  <span class="badge" :class="'badge--' + badge.tone">{{ badge.label }}</span>
</template>

<style scoped>
.badge { display: inline-block; min-width: 64px; padding: 3px 10px; border-radius: 20px; text-align: center; white-space: nowrap; font-size: 12px; }
.badge--neutral { color: #53534e; background: #e7e6df; }
.badge--pending { color: #704a09; background: #ffefb4; }
.badge--good { color: #11643e; background: #e3f1e7; }
.badge--bad { color: #a7212b; background: #fae7e8; }
</style>
