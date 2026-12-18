<script setup lang="ts">
import { ref } from 'vue'
import { ElButton } from 'element-plus'
import { indexLabels, indexTones, knowledgeApi, type KnowledgeRow } from '../api/knowledge'
import { useOperationsPage } from '../use-operations-page'
import OperationsList from '../components/OperationsList.vue'
import OperationsDialog from '../components/OperationsDialog.vue'
import StatusBadge from '../components/StatusBadge.vue'

const { filters, page, result, loading, listError, feedback, busy, writeError, load, search, clear, write } =
  useOperationsPage(knowledgeApi.page, { keyword: '', category: '', publishStatus: '', indexStatus: '' })
const selection = ref<{ row: KnowledgeRow; action: '发布' | '下线' | '重试索引' }>()
const reason = ref('')

function open(row: KnowledgeRow, action: NonNullable<typeof selection.value>['action']) {
  writeError.value = reason.value = ''
  selection.value = { row, action }
}

function submit() {
  const pending = selection.value
  if (!pending) return
  const { row, action } = pending
  void write(async (token) => {
    if (action === '重试索引') {
      const updated = await knowledgeApi.retry(token, row.id)
      return '重试已提交。服务端返回 ' + indexLabels[updated.indexStatus] + '。'
    }
    const text = reason.value.trim()
    const updated = await knowledgeApi.status(token, {
      id: row.id, publishStatus: action === '发布' ? 1 : 0, ...(text ? { reason: text } : {}),
    })
    return updated.searchable ? '文档已发布，可被课程助手检索。' : '文档已下线。'
  }, () => { selection.value = undefined })
}
</script>

<template>
  <OperationsList title="知识库管理" :loading="loading" :error="listError" :empty="result?.records.length === 0"
    :page="page" :pages="result?.pages" :total="result?.total" @search="search" @clear="clear" @load="load">
    <template #header><RouterLink class="knowledge-link primary" to="/knowledge/new">新建或导入</RouterLink></template>
    <template #filters>
      <label class="operation-keyword">关键词<input v-model="filters.keyword" type="search" maxlength="200" placeholder="标题或摘要" /></label>
      <label>知识分类<input v-model="filters.category" maxlength="50" placeholder="精确匹配分类" /></label>
      <label>发布状态<select v-model="filters.publishStatus">
        <option value="">全部</option><option value="0">未发布</option><option value="1">已发布</option>
      </select></label>
      <label>索引状态<select v-model="filters.indexStatus">
        <option value="">全部</option>
        <option v-for="(label, state) in indexLabels" :key="label" :value="String(state)">{{ label }}</option>
      </select></label>
    </template>
    <template #feedback>
      <p v-if="feedback" class="governance-success" role="status">{{ feedback }}</p>
      <p v-if="writeError && !selection" class="notice" role="alert">{{ writeError }}</p>
    </template>
    <thead><tr>
      <th scope="col">文档 ID</th><th scope="col">文档标题</th><th scope="col">知识分类</th>
      <th scope="col">发布状态</th><th scope="col">索引状态</th><th scope="col">操作</th>
    </tr></thead>
    <tbody><tr v-for="row in result?.records" :key="row.id">
      <td>{{ row.id }}</td><td><strong>{{ row.title }}</strong></td><td>{{ row.category || '—' }}</td>
      <td><StatusBadge :tone="row.publishStatus ? 'good' : 'neutral'">{{ row.publishStatus ? '已发布' : '未发布' }}</StatusBadge></td>
      <td><StatusBadge :tone="indexTones[row.indexStatus]">{{ indexLabels[row.indexStatus] }}</StatusBadge><small v-if="row.indexFailReason">{{ row.indexFailReason }}</small></td>
      <td><div class="governance-actions">
        <RouterLink class="knowledge-link" :to="{ name: 'knowledge-edit', params: { id: row.id } }">编辑</RouterLink>
        <ElButton v-if="row.publishStatus" class="action" @click="open(row, '下线')">下线</ElButton>
        <ElButton v-else class="action" :disabled="row.indexStatus !== 2" @click="open(row, '发布')">发布</ElButton>
        <ElButton v-if="row.indexStatus === 0 || row.indexStatus === 3" class="action" @click="open(row, '重试索引')">重试索引</ElButton>
      </div></td>
    </tr></tbody>
    <template #footer>
      <div class="governance-panel knowledge-note">
        <p>课程助手仅检索已发布且已索引的文档。</p>
        <ElButton class="action" :disabled="loading || busy" @click="load()">刷新索引状态</ElButton>
      </div>
      <OperationsDialog v-if="selection" :title="'确认' + selection.action" :submit-label="selection.action"
        :busy="busy" :error="writeError" @close="selection = undefined" @submit="submit">
        <p class="wide"><strong>{{ selection.row.title }}</strong> · {{ selection.row.id }}</p>
        <p v-if="selection.action === '重试索引'" class="wide">重新投递索引任务，保留当前发布状态。</p>
        <p v-if="selection.action === '下线'" class="wide">下线后文档将停止参与助手检索，保留已有索引。</p>
        <label v-if="selection.action === '下线'" class="wide">下线原因（选填）<textarea v-model="reason" maxlength="500" /></label>
      </OperationsDialog>
    </template>
  </OperationsList>
</template>

<style src="../knowledge.css"></style>
