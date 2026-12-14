<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, shallowRef } from 'vue'
import { ElButton, ElInput } from 'element-plus'
import { Search } from '@element-plus/icons-vue'
import { ApiError, errorMessage } from '../api/client'
import { courseApi, type AuditRecord, type AuditStatus, type CourseRecord, type CourseWrite, type Page, type PublishStatus } from '../api/courses'
import CourseActionDialog, { type CourseAction } from '../components/CourseActionDialog.vue'
import CourseEditor from '../components/CourseEditor.vue'
import CourseTag from '../components/CourseTag.vue'
import PanelState from '../components/PanelState.vue'
import { useSessionStore } from '../stores/session'

const props = defineProps<{ mode: 'audit' | 'manage' }>()
const session = useSessionStore()
const isAudit = computed(() => props.mode === 'audit')
const title = computed(() => isAudit.value ? '课程审核' : '课程管理')
const auditFilters = [
  { value: 0, label: '草稿' }, { value: 1, label: '待审核' },
  { value: 2, label: '已通过' }, { value: 3, label: '已驳回' },
] as const
const publicationFilters = [
  { value: undefined, label: '全部' }, { value: 1, label: '已上架' }, { value: 0, label: '未上架' },
] as const

const pageSize = 10
const keyword = ref('')
const status = ref<AuditStatus | undefined>(isAudit.value ? 1 : undefined)
const applied = shallowRef({ keyword: '', status: status.value })
const page = ref(1)
const results = shallowRef<Page<CourseRecord>>()
const loading = ref(true)
const queryError = ref('')
const action = shallowRef<CourseAction>()
const editor = shallowRef<{ course?: CourseRecord }>()
const saving = ref(false)
const actionError = ref('')
const feedback = shallowRef<{ tone: 'success' | 'error'; message: string }>()
let request: AbortController | undefined
let disposed = false

const emptyMessage = computed(() => {
  if (results.value?.records.length !== 0) return ''
  if (isAudit.value && applied.value.status === 1 && !applied.value.keyword) return '暂无待审核课程。'
  return '暂无符合条件的课程。'
})

async function loadPage() {
  const token = session.token
  if (!token || disposed) return
  request?.abort()
  const current = new AbortController()
  request = current
  loading.value = true
  queryError.value = ''

  try {
    const { keyword: term, status: selection } = applied.value
    const query = { keyword: term || undefined, page: page.value, pageSize }
    const response = isAudit.value
      ? await courseApi.auditPage(token, { ...query, auditStatus: selection }, current.signal)
      : await courseApi.page(token, { ...query, status: selection as PublishStatus | undefined }, current.signal)
    if (current.signal.aborted) return
    const lastPage = Math.max(response.pages, 1)
    if (page.value > lastPage) {
      page.value = lastPage
      await loadPage()
      return
    }
    results.value = response
  } catch (error) {
    if (!current.signal.aborted) {
      results.value = undefined
      queryError.value = errorMessage(error)
    }
  } finally {
    if (!current.signal.aborted) loading.value = false
  }
}

function search() {
  applied.value = { keyword: keyword.value.trim(), status: status.value }
  page.value = 1
  feedback.value = undefined
  void loadPage()
}

function clearFilters() {
  keyword.value = ''
  status.value = isAudit.value ? 1 : undefined
  search()
}

function changePage(next: number) {
  page.value = next
  void loadPage()
}

function openAudit(course: CourseRecord) {
  if (!isAudit.value) return
  actionError.value = ''
  action.value = { kind: course.auditStatus === 1 ? 'audit' : 'detail', course: course as AuditRecord }
}

function openPublication(course: CourseRecord) {
  if (course.status === 0 && course.auditStatus !== 2) return
  actionError.value = ''
  action.value = { kind: course.status === 0 ? 'publish' : 'unpublish', course }
}

function openCourseEditor(course?: CourseRecord) {
  editor.value = { course }
  actionError.value = ''
}

async function staleCourse() {
  editor.value = undefined
  feedback.value = { tone: 'error', message: '课程版本已变化。请核对刷新后的资料，再重新编辑。' }
  await loadPage()
}

async function saveCourse(draft: Partial<CourseWrite>) {
  const current = editor.value
  const token = session.token
  if (!current || !token || saving.value) return
  if (draft.name === '') {
    actionError.value = '请输入课程名称。'
    return
  }
  if (current.course && Object.keys(draft).length === 0) {
    editor.value = undefined
    return
  }
  saving.value = true
  actionError.value = ''
  feedback.value = undefined
  try {
    const result = current.course
      ? await courseApi.edit(token, { ...draft, id: current.course.id, version: current.course.version })
      : await courseApi.create(token, draft as CourseWrite)
    editor.value = undefined
    feedback.value = { tone: 'success', message: current.course ? '课程已更新。' : '已新建课程 ' + result.id + '，当前未上架。' }
    await loadPage()
  } catch (error) {
    if (error instanceof ApiError && error.code === 1208) {
      await staleCourse()
    } else if (!(error instanceof ApiError) || error.code === -1) {
      editor.value = undefined
      feedback.value = { tone: 'error', message: '保存结果待确认。请核对课程列表后再操作。' }
      await loadPage()
    } else {
      actionError.value = errorMessage(error)
    }
  } finally {
    saving.value = false
  }
}

function closeAction() {
  if (!saving.value) action.value = undefined
}

async function confirmAction(result: 2 | 3, text: string) {
  const current = action.value
  const token = session.token
  if (!current || current.kind === 'detail' || !token || saving.value) return
  saving.value = true
  actionError.value = ''
  feedback.value = undefined
  try {
    let message: string
    if (current.kind === 'audit') {
      await courseApi.audit(token, {
        courseId: current.course.id,
        auditStatus: result,
        ...(text ? { remark: text } : {}),
        version: current.course.version,
      })
      message = result === 2 ? '审核已通过。请在课程管理中单独确认上架。' : '审核已驳回。教练可查看原因并重新提审。'
    } else {
      const changed = await courseApi.publish(token, {
        id: current.course.id,
        status: current.kind === 'publish' ? 1 : 0,
        ...(current.kind === 'unpublish' && text ? { reason: text } : {}),
      })
      message = changed.status === 1 ? '课程已上架。' : '课程已下架，受影响场次 ' + changed.affectedSchedules + ' 个。'
    }
    feedback.value = { tone: 'success', message }
    action.value = undefined
    await loadPage()
  } catch (error) {
    if (error instanceof ApiError && [1208, 1601, 1602].includes(error.code)) {
      const message = error.code === 1208
        ? '课程版本已变更。请核对重新加载的记录后再操作。'
        : error.code === 1601
          ? '课程已不处于待审核状态，正在重新读取列表。'
          : '课程审核通过后方可上架，正在重新读取列表。'
      action.value = undefined
      feedback.value = { tone: 'error', message }
      await loadPage()
    } else {
      actionError.value = errorMessage(error)
    }
  } finally {
    saving.value = false
  }
}

onMounted(loadPage)
onUnmounted(() => {
  disposed = true
  request?.abort()
})
</script>

<template>
  <main class="courses">
    <div class="course-heading">
      <h1><span class="slash" aria-hidden="true"></span>{{ title }}</h1>
      <ElButton v-if="!isAudit" class="action action--primary" @click="openCourseEditor()">新建课程</ElButton>
    </div>
    <form class="filters" @submit.prevent="search">
      <div class="keyword">
        <label for="course-keyword">关键词</label>
        <ElInput id="course-keyword" v-model="keyword" :prefix-icon="Search" maxlength="50" placeholder="请输入课程名称" />
      </div>
      <fieldset class="status-filters">
        <legend class="filter-legend">{{ isAudit ? '审核状态' : '上架状态' }}</legend>
        <div class="status-options">
          <label v-for="option in isAudit ? auditFilters : publicationFilters" :key="option.label" class="filter-pill">
            <input v-model="status" type="radio" name="course-status" :value="option.value" />
            <span>{{ option.label }}</span>
          </label>
        </div>
      </fieldset>
      <div class="filter-actions">
        <ElButton class="action action--primary" native-type="submit">查询</ElButton>
        <ElButton class="action" @click="clearFilters">清除</ElButton>
      </div>
    </form>

    <p v-if="feedback" :class="feedback.tone === 'error' ? 'notice' : 'success'" :role="feedback.tone === 'error' ? 'alert' : 'status'">
      {{ feedback.message }}
    </p>

    <section class="results" :aria-label="title + '列表'" :aria-busy="loading">
      <PanelState :loading="loading" :error="queryError" :empty="emptyMessage" @retry="loadPage">
        <div v-if="results?.records.length" class="table-scroll" tabindex="0" :aria-label="title + '表格'">
          <table :class="{ 'audit-table': isAudit }">
            <thead>
              <tr>
                <th scope="col" class="id-cell">课程 ID</th>
                <th scope="col" class="name-cell">课程名称</th>
                <th v-if="!isAudit" scope="col" class="compact-cell">课程时长</th>
                <th scope="col" class="compact-cell">审核状态</th>
                <th v-if="isAudit" scope="col" class="version-cell">版本</th>
                <th v-if="isAudit" scope="col" class="remark-cell">审核意见</th>
                <th scope="col" class="compact-cell">上架状态</th>
                <th scope="col" class="actions-cell">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="course in results.records" :key="course.id">
                <td class="course-id">{{ course.id }}</td>
                <th scope="row" class="course-name">{{ course.name }}</th>
                <td v-if="!isAudit">{{ course.durationMinutes }} 分钟</td>
                <td><CourseTag kind="audit" :status="course.auditStatus" /></td>
                <td v-if="isAudit">v{{ course.version }}</td>
                <td v-if="isAudit" class="remark-cell">{{ course.auditRemark || '—' }}</td>
                <td><CourseTag kind="publication" :status="course.status" /></td>
                <td class="row-actions">
                  <template v-if="isAudit">
                    <ElButton v-if="course.auditStatus === 1" class="action action--primary" @click="openAudit(course)">审核</ElButton>
                    <ElButton v-else class="action" @click="openAudit(course)">查看</ElButton>
                  </template>
                  <template v-else>
                    <ElButton class="action" @click="openCourseEditor(course)">编辑</ElButton>
                    <ElButton
                      class="action" :class="{ 'action--primary': course.status === 0 && course.auditStatus === 2 }"
                      :disabled="course.status === 0 && course.auditStatus !== 2"
                      @click="openPublication(course)"
                    >{{ course.status === 1 ? '下架' : '上架' }}</ElButton>
                    <p v-if="course.status === 0 && course.auditStatus !== 2" class="blocked-reason">审核通过后可上架</p>
                  </template>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </PanelState>
      <nav v-if="results && results.total > 0 && !loading" class="pagination" aria-label="课程分页">
        <span>共 {{ results.total }} 门 · 第 {{ page }} / {{ results.pages }} 页</span>
        <div>
          <ElButton class="action" :disabled="page <= 1" @click="changePage(page - 1)">上一页</ElButton>
          <ElButton class="action" :disabled="page >= results.pages" @click="changePage(page + 1)">下一页</ElButton>
        </div>
      </nav>
    </section>

    <p v-if="isAudit" class="audit-note">默认查询待审核课程。审核通过后，可在课程管理单独上架。</p>
    <CourseEditor v-if="editor" :row="editor.course" :saving="saving" :error="actionError"
      @close="editor = undefined" @stale="staleCourse" @submit="saveCourse" />
    <CourseActionDialog
      v-if="action" :action="action" :saving="saving" :error="actionError"
      @close="closeAction" @submit="confirmAction"
    />
  </main>
</template>

<style scoped>
.courses { display: grid; gap: 16px; padding: 19px 20px 28px; font-size: 13px; }
.course-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
h1 { display: flex; align-items: center; gap: 8px; font-size: 24px; font-weight: 900; min-height: 36px; }
h1 .slash { width: 12px; height: 24px; }
.filters, .results, .audit-note {
  min-width: 0;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface);
}
.filters {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px 12px;
  padding: 12px 16px;
}
.keyword, .status-options, .filter-actions { display: flex; align-items: center; gap: 8px; }
.keyword label, .filter-legend { font-weight: 750; white-space: nowrap; }
.keyword :deep(.el-input) { width: 200px; --el-input-height: 34px; }
.status-filters { min-width: 0; margin: 0; padding: 0; border: 0; }
.filter-legend { float: left; padding: 0; margin-inline-end: 8px; line-height: 34px; }
.status-options { flex-wrap: wrap; gap: 6px; }
.filter-pill { position: relative; cursor: pointer; }
.filter-pill input { position: absolute; width: 1px; height: 1px; margin: 0; opacity: 0; }
.filter-pill span {
  display: block;
  padding: 6px 11px;
  border: 1px solid var(--line);
  border-radius: 20px;
  white-space: nowrap;
}
.filter-pill input:checked + span { border-color: var(--accent); background: var(--accent); font-weight: 750; }
.filter-pill input:focus-visible + span { outline: 2px solid var(--focus); outline-offset: 2px; }
.filter-actions { margin-inline-start: auto; }
.filter-actions :deep(.el-button), .pagination :deep(.el-button) { margin: 0; }
.filter-actions :deep(.el-button) { min-width: 67px; }

.table-scroll { overflow: auto; border-radius: 8px 8px 0 0; }
table { width: 100%; min-width: 690px; border-collapse: collapse; table-layout: fixed; }
.audit-table { min-width: 765px; }
th, td { text-align: left; padding: 12px 14px; border-bottom: 1px solid var(--line); }
thead { color: var(--muted); background: var(--paper); }
thead th { padding-block: 13px; }
.id-cell { width: 18%; }
.name-cell { width: 25%; }
.compact-cell { width: 12%; }
.actions-cell { width: 19%; }
.audit-table .name-cell { width: 22%; }
.audit-table .actions-cell { width: 11%; }
.version-cell { width: 7%; }
.remark-cell { overflow-wrap: anywhere; white-space: pre-wrap; }
.course-id { font-size: 12px; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
.course-name { overflow-wrap: anywhere; font-weight: 750; }
.row-actions :deep(.el-button) { min-width: 56px; min-height: 30px; margin: 1px 5px 1px 0; }
.blocked-reason { color: var(--muted); font-size: 11px; margin-top: 3px; }
.results :deep(.panel-status) { padding: 16px; }
.pagination { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 8px; padding: 10px 14px; color: var(--muted); }
.pagination > div { display: flex; gap: 8px; }
.audit-note, .success { padding: 10px 14px; color: var(--muted); }
.success { background: #eaf4ea; border-radius: 6px; color: #1a5c34; }
@media (max-width: 700px) {
  .courses { padding: 14px; }
  .filters { padding: 10px; }
  .keyword :deep(.el-input) { width: min(200px, calc(100vw - 115px)); }
}
</style>
