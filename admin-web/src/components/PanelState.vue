<script setup lang="ts">
import { ElButton } from 'element-plus'
defineProps<{ loading: boolean; error: string; empty?: string }>()
defineEmits<{ retry: [] }>()
</script>

<template>
  <p v-if="loading" class="panel-status" role="status">正在加载数据…</p>
  <div v-else-if="error" class="panel-status panel-status--error">
    <p role="alert">{{ error }}</p>
    <ElButton class="action" @click="$emit('retry')">重试</ElButton>
  </div>
  <p v-else-if="empty" class="panel-status" role="status">{{ empty }}</p>
  <slot v-else />
</template>

<style scoped>
.panel-status { color: var(--muted); padding: 16px 0; font-size: 13px; }
.panel-status--error { display: flex; align-items: center; gap: 12px; color: var(--danger); }
</style>
