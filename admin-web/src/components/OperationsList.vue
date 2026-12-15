<script setup lang="ts">
import { ElButton } from 'element-plus'
import PanelState from './PanelState.vue'
import '../governance.css'

defineProps<{ title: string; loading: boolean; error: string; empty: boolean; page: number; pages?: number; total?: number }>()
defineEmits<{ search: []; clear: []; load: [page: number] }>()
</script>

<template>
  <main class="governance operations">
    <header class="governance-header">
      <h1><span class="slash" aria-hidden="true"></span>{{ title }}</h1>
      <slot name="header" />
    </header>
    <form class="schedule-filters governance-filters" @submit.prevent="$emit('search')">
      <slot name="filters" />
      <div class="governance-actions operation-filter-actions">
        <ElButton class="action action--primary" native-type="submit">查询</ElButton>
        <ElButton class="action" @click="$emit('clear')">清除</ElButton>
      </div>
    </form>
    <slot name="feedback" />
    <section class="governance-panel" :aria-label="title + '列表'" :aria-busy="loading">
      <PanelState :loading="loading" :error="error" :empty="empty ? '暂无符合条件的记录。' : ''" @retry="$emit('load', page)">
        <div class="governance-scroll" tabindex="0" :aria-label="title + '数据表格'"><table><slot /></table></div>
      </PanelState>
      <nav v-if="total && pages" class="governance-pagination" :aria-label="title + '分页'">
        <span>共 {{ total }} 条 · 第 {{ page }} / {{ pages }} 页</span>
        <div class="governance-actions">
          <ElButton class="action" :disabled="page <= 1" @click="$emit('load', page - 1)">上一页</ElButton>
          <ElButton class="action" :disabled="page >= pages" @click="$emit('load', page + 1)">下一页</ElButton>
        </div>
      </nav>
    </section>
    <slot name="footer" />
  </main>
</template>

<style>
.operations .governance-filters { display: flex; align-items: end; gap: 10px 14px; flex-wrap: wrap; }
.operations .governance-filters label { flex: 0 1 132px; }
.operations .governance-filters .operation-keyword { flex-basis: 230px; }
.operation-filter-actions { margin-left: auto; }
.operations td.operation-id { width: 180px; font-variant-numeric: tabular-nums; }
.operations table small { display: block; color: var(--muted); }
.operations td.operation-actions { white-space: nowrap; }
.operations .governance-actions { flex-wrap: wrap; }
.operations table p { overflow-wrap: anywhere; white-space: pre-wrap; }
.operations th { padding-block: 13px; }
.operations td { padding-block: 15px; }
</style>
