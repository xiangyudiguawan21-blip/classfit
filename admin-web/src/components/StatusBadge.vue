<script setup lang="ts">
defineProps<{ tone: 'neutral' | 'pending' | 'good' | 'bad' }>()
</script>

<template>
  <span class="badge" :class="'badge--' + tone"><slot /></span>
</template>

<style scoped>
.badge { display: inline-block; min-width: 64px; padding: 3px 10px; border-radius: 20px; text-align: center; white-space: nowrap; font-size: 12px; }
.badge--neutral { color: #53534e; background: #e7e6df; }
.badge--pending { color: #704a09; background: #ffefb4; }
.badge--good { color: #11643e; background: #e3f1e7; }
.badge--bad { color: #a7212b; background: #fae7e8; }
</style>
