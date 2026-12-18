<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElButton } from 'element-plus'
import { errorMessage, ApiError } from '../api/client'
import { indexLabels, indexTones, knowledgeApi, type KnowledgeRow } from '../api/knowledge'
import { useSessionStore } from '../stores/session'
import PanelState from '../components/PanelState.vue'
import StatusBadge from '../components/StatusBadge.vue'

const route = useRoute()
const session = useSessionStore()
const id = typeof route.params.id === 'string' ? route.params.id : ''
const fields = reactive({ title: '', category: '', summary: '', source: '', content: '', tags: '' })
const original = ref<KnowledgeRow>()
const loading = ref(false)
const loadError = ref('')
const saveError = ref('')
const saved = ref('')
const saving = ref(false)
const created = ref(false)
const replaceTags = ref(false)
const controller = new AbortController()

async function load() {
  if (!id || !session.token) return
  loading.value = true
  loadError.value = ''
  try {
    // The contract has no detail endpoint. Read the exact ID from the paginated data.
    let page = 1
    for (;;) {
      const data = await knowledgeApi.page(session.token, { page, pageSize: 100 }, controller.signal)
      const row = data.records.find((item) => item.id === id)
      if (row) {
        original.value = row
        Object.assign(fields, { title: row.title, category: row.category ?? '', summary: row.summary ?? '', source: row.source ?? '', content: '', tags: '' })
        replaceTags.value = false
        return
      }
      if (page >= data.pages) throw new ApiError(1003, '知识文档不存在。')
      page++
    }
  } catch (error) {
    if (!controller.signal.aborted) loadError.value = errorMessage(error)
  } finally {
    loading.value = false
  }
}

async function save() {
  if (!session.token || saving.value || created.value || (id && !original.value)) return
  saveError.value = saved.value = ''
  const title = fields.title.trim()
  const category = fields.category.trim()
  const summary = fields.summary.trim()
  const source = fields.source.trim()
  const content = fields.content.trim()
  const tags = fields.tags.split(/[，,]/).map((tag) => tag.trim()).filter(Boolean)
  if (!title || (!id && !content)) {
    saveError.value = '请填写标题和正文。'
    return
  }
  if ((!id || replaceTags.value) && (tags.length > 10 || tags.join(',').length > 255)) {
    saveError.value = '最多 10 个标签，合计不超过 255 个字符（含分隔符）。'
    return
  }
  saving.value = true
  try {
    const before = original.value
    const data = before ? {
      ...(title !== before.title ? { title } : {}),
      ...(category !== (before.category ?? '') ? { category } : {}),
      ...(summary !== (before.summary ?? '') ? { summary } : {}),
      ...(source !== (before.source ?? '') ? { source } : {}),
      ...(content ? { content: fields.content } : {}),
      ...(replaceTags.value ? { tags } : {}),
    } : { title, category, summary, source, content: fields.content, tags }
    if (id && !Object.keys(data).length) {
      saveError.value = '请先修改文档。'
      return
    }
    const result = id ? await knowledgeApi.edit(session.token, { ...data, id }) : await knowledgeApi.create(session.token, data)
    saved.value = '已保存文档 ' + result.id + '。服务端返回 ' + indexLabels[result.indexStatus] + '。'
    if (id) await load()
    else created.value = true
  } catch (error) {
    saveError.value = errorMessage(error)
  } finally {
    saving.value = false
  }
}

const mode = ref<'file' | 'urls'>('file')
const file = ref<File>()
const urlsText = ref('')
const tag = ref('')
const publish = ref('0')
const importing = ref(false)
const importError = ref('')
const result = ref<Awaited<ReturnType<typeof knowledgeApi.import>>>()
const currentStates = ref<Record<string, KnowledgeRow['indexStatus']>>({})
const refreshing = ref(false)
const remaining = computed(() => result.value?.tasks.some((task) => (currentStates.value[task.docId] ?? task.indexStatus) < 2))

function pick(event: Event) {
  file.value = (event.target as HTMLInputElement).files?.[0]
}

async function refreshImport() {
  const token = session.token
  if (!result.value || !token || refreshing.value) return
  refreshing.value = true
  importError.value = ''
  const pending = new Set(result.value.tasks.map((task) => task.docId))
  const next: typeof currentStates.value = {}
  try {
    for (let page = 1; pending.size; page++) {
      const rows = await knowledgeApi.page(token, { page, pageSize: 100 }, controller.signal)
      for (const row of rows.records) if (pending.delete(row.id)) next[row.id] = row.indexStatus
      if (page >= rows.pages) break
    }
    currentStates.value = { ...currentStates.value, ...next }
    if (pending.size) importError.value = '部分文档暂未读到最新状态。未更新的条目保留上次读取结果。'
  } catch (error) {
    if (!controller.signal.aborted) importError.value = errorMessage(error)
  } finally {
    refreshing.value = false
  }
}

async function runImport() {
  if (!session.token || importing.value || refreshing.value) return
  importError.value = ''
  const form = new FormData()
  const label = tag.value.trim()
  if (label.includes(',') || label.includes('，')) {
    importError.value = '统一标签请填写单个标签，不能包含逗号。'
    return
  }
  if (mode.value === 'file') {
    const selected = file.value
    if (!selected || !/\.(md|txt)$/i.test(selected.name) || !selected.size || selected.size > 10 * 1024 * 1024) {
      importError.value = '请选择一个非空的 Markdown 或 TXT 文件，最大 10 MB。'
      return
    }
    form.append('file', selected)
  } else {
    const urls = urlsText.value.split(/\r?\n/).map((url) => url.trim()).filter(Boolean)
    if (!urls.length || urls.length > 20 || urls.some((url) => {
      if (url.length > 2048) return true
      try { return !['http:', 'https:'].includes(new URL(url).protocol) } catch { return true }
    })) {
      importError.value = '请输入 1–20 个有效的 HTTP(S) URL，每行一条，每条最多 2048 个字符。'
      return
    }
    urls.forEach((url, index) => form.append('urls[' + index + ']', url))
  }
  form.append('defaultPublishStatus', publish.value)
  if (label) form.append('tag', label)
  importing.value = true
  result.value = undefined
  currentStates.value = {}
  try {
    result.value = await knowledgeApi.import(session.token, form, mode.value === 'urls', controller.signal)
    await refreshImport()
  } catch (error) {
    importError.value = errorMessage(error)
  } finally {
    importing.value = false
  }
}

onMounted(load)
onUnmounted(() => controller.abort())
</script>

<template>
  <main class="governance">
    <header class="governance-header">
      <h1><span class="slash" aria-hidden="true"></span>知识编辑与导入</h1>
      <RouterLink class="knowledge-link" to="/knowledge">返回知识库</RouterLink>
    </header>
    <div class="knowledge-editor">
      <section class="governance-panel">
        <h2>单篇知识编辑</h2>
        <PanelState :loading="loading" :error="loadError" empty="" @retry="load">
          <form class="edit-fields" @submit.prevent="save">
            <label class="wide">文档标题<input v-model="fields.title" maxlength="200" required /></label>
            <label>知识分类<input v-model="fields.category" maxlength="50" /></label>
            <label>来源<input v-model="fields.source" maxlength="255" /></label>
            <label class="wide">摘要<textarea v-model="fields.summary" maxlength="500" /></label>
            <label class="wide">知识正文<textarea v-model="fields.content" class="document-content" maxlength="50000"
              :required="!id" :placeholder="id ? '输入完整的新正文。留空保留现有正文。' : '支持纯文本或 Markdown。'" /></label>
            <p v-if="id" class="wide editor-note">当前接口不提供正文和标签回显。替换正文会重建索引。</p>
            <div v-if="id" class="wide"><label style="display:inline"><input v-model="replaceTags" type="checkbox" style="width:auto;height:auto" /> 替换标签</label></div>
            <label v-if="!id || replaceTags" class="wide">标签（逗号分隔）<input v-model="fields.tags" maxlength="255" /></label>
            <p v-if="id && replaceTags" class="wide editor-note">标签输入框留空会清空现有标签。</p>
            <div class="wide governance-actions">
              <ElButton class="action action--primary" native-type="submit" :loading="saving" :disabled="created">{{ id ? '保存修改' : '保存为未发布' }}</ElButton>
              <RouterLink v-if="saved" class="knowledge-link" to="/knowledge">到列表查看索引</RouterLink>
            </div>
            <p v-if="saved" class="wide governance-success" role="status">{{ saved }}</p>
            <p v-if="saveError" class="wide notice" role="alert">{{ saveError }}</p>
          </form>
        </PanelState>
      </section>
      <section class="governance-panel">
        <h2>批量导入</h2>
        <form class="edit-fields" @submit.prevent="runImport">
          <label class="wide">导入方式<select v-model="mode" :disabled="importing"><option value="file">上传文件</option><option value="urls">远程 URL 列表</option></select></label>
          <label v-if="mode === 'file'" class="wide upload-box">单个 UTF-8 Markdown / TXT 文件（最大 10 MB）
            <input type="file" accept=".md,.txt" :disabled="importing" @change="pick" />
          </label>
          <label v-else class="wide">公开 HTTP(S) URL（每行一条，最多 20 条）<textarea v-model="urlsText" :disabled="importing" /></label>
          <label>统一标签<input v-model="tag" maxlength="20" :disabled="importing" /></label>
          <label>发布意向<select v-model="publish" :disabled="importing">
            <option value="0">未发布</option><option value="1">索引成功后自动发布</option>
          </select></label>
          <div class="wide"><ElButton class="action action--primary" native-type="submit" :loading="importing" :disabled="refreshing">导入文档</ElButton></div>
        </form>
        <p v-if="importError" class="notice" role="alert">{{ importError }}</p>
        <div v-if="result" class="knowledge-result" aria-live="polite">
          <h2>导入结果</h2>
          <p>批次 {{ result.batchId }}</p>
          <p>共 {{ result.total }} 条，受理 {{ result.accepted }} 条，拒绝 {{ result.rejected }} 条。</p>
          <ul>
            <li v-for="task in result.tasks" :key="task.docId">
              文档 {{ task.docId }}
              <StatusBadge :tone="indexTones[currentStates[task.docId] ?? task.indexStatus]">{{ indexLabels[currentStates[task.docId] ?? task.indexStatus] }}</StatusBadge>
            </li>
            <li v-for="failure in result.failures" :key="failure.source">{{ failure.source }} · {{ failure.code }} · {{ failure.message }}</li>
          </ul>
          <p v-if="remaining">后台正在处理索引，可刷新查看最新状态。</p>
          <ElButton class="action" :loading="refreshing" :disabled="importing" @click="refreshImport">刷新导入项状态</ElButton>
        </div>
      </section>
    </div>
  </main>
</template>

<style src="../governance.css"></style>
<style src="../edit-fields.css"></style>
<style src="../knowledge.css"></style>
