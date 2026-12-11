<script setup lang="ts">
defineProps<{ stacked?: boolean }>()
</script>

<template>
  <div class="brand" :class="{ 'brand--stacked': stacked }">
    <span class="brand__word"><span class="slash" aria-hidden="true"></span>ClassFit</span>
    <span class="brand__caption">管理后台</span>
  </div>
</template>

<style scoped>
.brand { display: flex; align-items: center; gap: 6px; }
.brand--stacked { align-items: flex-start; flex-direction: column; gap: 1px; }
.brand__word {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  font-size: 30px;
  font-family: "Arial Black", Arial, sans-serif;
  font-synthesis: style weight;
  font-weight: 950;
  font-style: italic;
  letter-spacing: -.6px;
  line-height: 1.04;
}
.brand__word .slash { width: 14px; height: 25px; }
.brand__caption { color: var(--muted); font-size: 13px; }
</style>
