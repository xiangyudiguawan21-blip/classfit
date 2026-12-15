<script setup lang="ts">
import { ref } from 'vue'
import { ElButton } from 'element-plus'
import { reviewApi, type ReviewDecision, type ReviewRow } from '../api/operations'
import { useOperationsPage } from '../use-operations-page'
import OperationsList from '../components/OperationsList.vue'
import OperationsDialog from '../components/OperationsDialog.vue'
import StatusBadge from '../components/StatusBadge.vue'

const labels = ['待审核', '已发布', '已隐藏']
const tones = ['pending', 'good', 'bad'] as const
const { filters, page, result, loading, listError, filterError, feedback, busy, writeError, load, search, clear, write } =
  useOperationsPage(reviewApi.page, { keyword: '', status: '', courseId: '', coachId: '', rating: '' })
const selection = ref<{ row: ReviewRow; decision: ReviewDecision }>()
const reason = ref('')
const formError = ref('')

function masked(nickname: string | null) {
  const head = Array.from(nickname?.trim() ?? '')[0]
  return head ? head + '＊' : '学员'
}

function open(row: ReviewRow, decision: ReviewDecision) {
  formError.value = writeError.value = reason.value = ''
  selection.value = { row, decision }
}

function close() { selection.value = undefined }

function submit() {
  const pending = selection.value
  if (!pending) return
  const { row, decision } = pending
  const text = reason.value.trim()
  writeError.value = formError.value = ''
  if (decision === 2 && (!text || text.length > 200)) {
    formError.value = '请填写隐藏原因，最多 200 个字符。'
    return
  }
  void write(async (token) => {
    const updated = await reviewApi.status(token, { id: row.id, status: decision, ...(decision === 2 ? { reason: text } : {}) })
    return '评价 ' + updated.id + ' ' + labels[updated.status] + '。'
  }, close)
}
</script>

<template>
  <OperationsList title="评价审核" :loading="loading" :error="listError" :empty="result?.records.length === 0"
    :page="page" :pages="result?.pages" :total="result?.total" @search="search" @clear="clear" @load="load">
    <template #filters>
      <label class="operation-keyword">关键词<input v-model="filters.keyword" type="search" maxlength="500" placeholder="评价内容" /></label>
      <label>审核状态<select v-model="filters.status">
        <option value="">待审核（默认）</option><option value="1">已发布</option><option value="2">已隐藏</option>
      </select></label>
      <label>课程 ID<input v-model="filters.courseId" inputmode="numeric" maxlength="19" /></label>
      <label>教练 ID<input v-model="filters.coachId" inputmode="numeric" maxlength="19" /></label>
      <label>评分<select v-model="filters.rating">
        <option value="">全部星级</option><option v-for="star in [1, 2, 3, 4, 5]" :key="star" :value="String(star)">{{ star }} 星</option>
      </select></label>
    </template>
    <template #feedback>
      <p v-if="feedback" class="governance-success" role="status">{{ feedback }}</p>
      <p v-if="filterError || writeError && !selection" class="notice" role="alert">{{ filterError || writeError }}</p>
    </template>
    <thead><tr>
      <th scope="col">评价 ID</th><th scope="col">课程 / 学员</th><th scope="col">评分</th>
      <th scope="col">评价内容</th><th scope="col">审核状态</th><th scope="col">操作</th>
    </tr></thead>
    <tbody>
      <tr v-for="row in result?.records" :key="row.id">
        <td class="operation-id">{{ row.id }}</td>
        <td><strong>{{ row.courseName || '—' }} · {{ masked(row.nickname) }}</strong><small>{{ row.coachName || '—' }}</small></td>
        <td>{{ row.rating }} 星</td>
        <td class="review-content"><p>{{ row.content || '—' }}</p><small v-if="row.tags?.length">{{ row.tags.join(' · ') }}</small></td>
        <td><StatusBadge :tone="tones[row.status]">{{ labels[row.status] }}</StatusBadge><small v-if="row.riskFlag">风控标记</small></td>
        <td><div class="governance-actions">
          <ElButton v-if="row.status !== 1" class="action" :class="{ 'action--primary': row.status === 0 }" @click="open(row, 1)">发布</ElButton>
          <ElButton v-if="row.status !== 2" class="action" @click="open(row, 2)">隐藏</ElButton>
        </div></td>
      </tr>
    </tbody>
    <template #footer>
      <OperationsDialog v-if="selection" :title="selection.decision === 1 ? '确认发布评价' : '确认隐藏评价'"
        submit-label="确认审核" :busy="busy" :error="formError || writeError" @close="close" @submit="submit">
        <p class="wide"><strong>{{ selection.row.courseName || '评价' }} · {{ selection.row.rating }} 星</strong> · ID {{ selection.row.id }}</p>
        <p class="wide review-full">{{ selection.row.content || '无文字评价' }}</p>
        <p v-if="selection.decision === 1" class="wide editor-note">发布后评价在课程和教练的公开评价中可见。</p>
        <label v-else class="wide">隐藏原因（必填）<textarea v-model="reason" maxlength="200" :disabled="busy" /></label>
      </OperationsDialog>
    </template>
  </OperationsList>
</template>

<style scoped>
.review-content { max-width: 380px; min-width: 145px; }
.review-content p { display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 3; overflow: hidden; }
.review-full { max-height: 24vh; overflow: auto; white-space: pre-wrap; }
</style>
