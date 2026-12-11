<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, shallowRef } from 'vue'
import { ElButton, ElDatePicker, ElConfigProvider } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { adminApi, TOP_COURSE_DAYS } from '../api/admin'
import { errorMessage } from '../api/client'
import type { Summary, TopCourses } from '../api/types'
import { todayInShanghai } from '../date'
import { useSessionStore } from '../stores/session'
import heroPhoto from '../assets/operations.png'
import PanelState from './PanelState.vue'

const session = useSessionStore()
const selectedDate = ref(todayInShanghai())
const appliedDate = ref(selectedDate.value)
const summary = shallowRef<Summary>()
const courses = shallowRef<TopCourses>()
const summaryLoading = ref(true)
const coursesLoading = ref(true)
const summaryError = ref('')
const coursesError = ref('')
let summaryRequest: AbortController | undefined
let coursesRequest: AbortController | undefined

const metrics = [
  { key: 'bookingCount', label: '预约数', detail: '当日预约', tone: 'lime' },
  { key: 'checkedInCount', label: '已核销', detail: '当日已完成核销', tone: 'dark' },
  { key: 'noShowCount', label: '爽约', detail: '当日未到场（爽约）', tone: 'neutral' },
  { key: 'pendingRefundCount', label: '处理中退款', detail: '处理中售后退款', tone: 'neutral' },
] as const

const maxCount = computed(() => Math.max(1, ...metrics.map(({ key }) => summary.value?.[key] ?? 0)))
const summaryEmpty = computed(() => {
  const current = summary.value
  return current && metrics.every(({ key }) => current[key] === 0) && current.activeGroupBuyCount === 0
})

async function fetchSummary() {
  const token = session.token
  if (!token) return
  summaryRequest?.abort()
  const request = new AbortController()
  summaryRequest = request
  summaryLoading.value = true
  summaryError.value = ''
  summary.value = undefined
  try {
    const data = await adminApi.summary(token, appliedDate.value, request.signal)
    if (!request.signal.aborted) summary.value = data
  } catch (error) {
    if (!request.signal.aborted) summaryError.value = errorMessage(error)
  } finally {
    if (!request.signal.aborted) summaryLoading.value = false
  }
}

async function fetchCourses() {
  const token = session.token
  if (!token) return
  coursesRequest?.abort()
  const request = new AbortController()
  coursesRequest = request
  coursesLoading.value = true
  coursesError.value = ''
  courses.value = undefined
  try {
    const data = await adminApi.topCourses(token, request.signal)
    if (!request.signal.aborted) courses.value = data
  } catch (error) {
    if (!request.signal.aborted) coursesError.value = errorMessage(error)
  } finally {
    if (!request.signal.aborted) coursesLoading.value = false
  }
}

function queryDate() {
  if (!selectedDate.value) return
  appliedDate.value = selectedDate.value
  void fetchSummary()
}

function refreshData() {
  void fetchSummary()
  void fetchCourses()
}

onMounted(refreshData)
onUnmounted(() => {
  summaryRequest?.abort()
  coursesRequest?.abort()
})
</script>

<template>
  <main class="dashboard">
    <div class="heading">
      <h1><span class="slash" aria-hidden="true"></span>概览看板</h1>
      <form class="date-query" @submit.prevent="queryDate">
        <label for="schedule-date">场次日期</label>
        <ElConfigProvider :locale="zhCn">
          <ElDatePicker
            id="schedule-date" v-model="selectedDate" type="date" value-format="YYYY-MM-DD"
            format="YYYY-MM-DD" :clearable="false" :editable="false"
          />
        </ElConfigProvider>
        <ElButton class="action action--primary" native-type="submit" :disabled="!selectedDate">查询日期</ElButton>
      </form>
    </div>

    <section class="panel hero" aria-labelledby="operations-title" :aria-busy="summaryLoading">
      <div class="hero-main">
        <div class="hero-heading">
          <p class="hero-kicker"><span class="slash" aria-hidden="true"></span>运营概览</p>
          <h2 id="operations-title">场次运营动态</h2>
        </div>
        <PanelState :loading="summaryLoading" :error="summaryError" @retry="fetchSummary">
          <dl v-if="summary" class="hero-metrics">
            <div v-for="metric in metrics" :key="metric.key">
              <dt>{{ metric.label }}</dt>
              <dd>{{ summary[metric.key] }}</dd>
            </div>
          </dl>
        </PanelState>
      </div>
      <div class="hero-photo" aria-hidden="true">
        <img :src="heroPhoto" alt="" />
      </div>
    </section>

    <div class="detail-grid">
      <section class="panel daily-panel" aria-labelledby="daily-title">
        <div class="panel-heading">
          <h2 id="daily-title"><span class="slash" aria-hidden="true"></span>单日经营指标（{{ appliedDate }}）</h2>
          <p>按场次开课日期归属</p>
        </div>
        <dl v-if="summary" class="bars">
          <div v-for="metric in metrics" :key="metric.key" class="bar-row">
            <dt>{{ metric.detail }}</dt>
            <dd>
              <span class="bar-track" aria-hidden="true">
                <span
                  class="bar-fill" :class="'bar-fill--' + metric.tone"
                  :style="{ width: (summary[metric.key] / maxCount * 100) + '%' }"
                ></span>
              </span>
              <strong>{{ summary[metric.key] }} 笔</strong>
            </dd>
          </div>
        </dl>
        <p v-if="summaryEmpty" class="context" role="status">该日期暂无预约、核销、退款或拼团数据。</p>
        <p v-else-if="!summary" class="context">{{ summaryLoading ? '等待总览数据…' : '请重试加载总览。' }}</p>
      </section>

      <div class="detail-side">
        <section class="panel brief" aria-labelledby="brief-title">
          <h2 id="brief-title"><span class="slash" aria-hidden="true"></span>运营摘要</h2>
          <dl>
            <div><dt>统计场次日期</dt><dd>{{ summary?.date ?? appliedDate }}</dd></div>
            <div><dt>当日预约 / 已核销</dt><dd>{{ summary ? summary.bookingCount + ' / ' + summary.checkedInCount : '—' }}</dd></div>
          </dl>
        </section>
        <section class="panel quick" aria-labelledby="quick-title">
          <h2 id="quick-title"><span class="slash" aria-hidden="true"></span>快捷入口</h2>
          <ElButton class="action" aria-label="刷新数据" @click="refreshData">刷新数据 <span aria-hidden="true">›</span></ElButton>
        </section>
      </div>
    </div>

    <div class="secondary-grid">
      <section class="panel ranking" aria-labelledby="ranking-title" :aria-busy="coursesLoading">
        <div class="panel-heading">
          <h2 id="ranking-title"><span class="slash" aria-hidden="true"></span>热门课程</h2>
          <p>近 {{ TOP_COURSE_DAYS }} 天 · 按预约量</p>
        </div>
        <PanelState
          :loading="coursesLoading" :error="coursesError"
          :empty="courses && courses.list.length === 0 ? '暂无近 30 天课程排行。' : ''"
          @retry="fetchCourses"
        >
          <table v-if="courses">
            <thead><tr><th scope="col">课程名称</th><th scope="col">预约数 / 已核销</th></tr></thead>
            <tbody>
              <tr v-for="course in courses.list" :key="course.courseId">
                <th scope="row"><span class="rank">{{ course.rank }}</span>{{ course.courseName }}</th>
                <td>{{ course.bookingCount }} / {{ course.checkedInCount }}</td>
              </tr>
            </tbody>
          </table>
        </PanelState>
      </section>

      <section class="panel groups" aria-labelledby="groups-title">
        <h2 id="groups-title"><span class="slash" aria-hidden="true"></span>拼团活动承接</h2>
        <dl class="group-count">
          <div>
            <dt>进行中拼团</dt>
            <dd><strong>{{ summary?.activeGroupBuyCount ?? '—' }}</strong><span v-if="summary"> 团</span></dd>
          </div>
        </dl>
      </section>
    </div>
  </main>
</template>

<style scoped>
.dashboard { display: grid; gap: 16px; padding: 16px 20px 28px; }
.heading, .date-query, .panel-heading { display: flex; align-items: center; gap: 8px; }
.heading, .panel-heading { justify-content: space-between; }
.heading { min-height: 38px; }
h1, h2 { display: flex; align-items: center; gap: 8px; color: var(--ink); }
h1 { font-size: 24px; font-weight: 900; line-height: 1.35; }
h1 .slash { width: 12px; height: 24px; }
h2 { font-size: 16px; font-weight: 850; }
h2 .slash { width: 8px; height: 17px; }
.date-query label, .panel-heading p, .context { color: var(--muted); font-size: 12px; }
.date-query { flex-wrap: wrap; }
.date-query :deep(.el-date-editor.el-input) { width: 156px; --el-input-height: 34px; }
.date-query :deep(.el-input__inner) { font-weight: 750; }

.panel { min-width: 0; padding: 13px 16px; border: 1px solid var(--line); border-radius: var(--radius); background: var(--surface); }
.hero { display: grid; grid-template-columns: minmax(0, 1fr) clamp(124px, 16.4vw, 210px); padding: 0; min-height: 152px; overflow: hidden; }
.hero-main { display: grid; grid-template-columns: minmax(174px, .97fr) 2.1fr; align-items: center; gap: 16px; padding: 19px 23px; }
.hero-kicker { display: flex; align-items: center; gap: 8px; color: var(--muted); font-size: 13px; font-weight: 750; }
.hero-kicker .slash { height: 16px; width: 8px; }
.hero h2 { margin-top: 5px; font-size: clamp(20px, 2vw, 28px); font-weight: 900; line-height: 1.2; }
.hero-metrics { display: grid; grid-template-columns: repeat(4, minmax(max-content, 1fr)); gap: 12px; }
.hero-metrics dt { color: var(--muted); font-size: 13px; }
.hero-metrics dd { font-family: "Arial Black", Arial, sans-serif; font-synthesis: style weight; font-size: 36px; font-weight: 950; font-style: italic; line-height: 1.2; font-variant-numeric: tabular-nums; }
.hero-metrics dd::after { content: ''; display: block; margin-top: 3px; width: 34px; height: 4px; border-radius: 5px; background: var(--accent); }
.hero-photo { position: relative; background: #dddcd6; overflow: hidden; }
.hero-photo img { position: absolute; width: 128%; height: 100%; left: 0; object-fit: cover; object-position: 82% 42%; filter: grayscale(1) contrast(1.08); transform: scaleX(-1); }
.hero-photo::after { content: ''; position: absolute; inset: 0 0 0 auto; width: 42px; background: var(--accent); clip-path: polygon(94% 0, 100% 0, 100% 100%, 0 100%); }

.detail-grid { display: grid; grid-template-columns: minmax(0, 1.38fr) minmax(0, 1fr); gap: 16px; }
.detail-side { display: grid; gap: 12px; grid-template-rows: repeat(2, minmax(100px, auto)); }
.daily-panel { padding: 16px 20px; min-height: 230px; }
.bars { display: grid; gap: 16px; margin-top: 17px; }
.bar-row, .bar-row dd { display: grid; align-items: center; gap: 12px; }
.bar-row { grid-template-columns: 132px minmax(0, 1fr); font-size: 13px; }
.bar-row dt { color: var(--muted); }
.bar-row dd { grid-template-columns: minmax(0, 1fr) minmax(40px, max-content); }
.bar-track, .bar-fill { display: block; height: 12px; border-radius: 20px; }
.bar-track { background: var(--paper); }
.bar-fill--lime { background: var(--accent); }
.bar-fill--dark { background: var(--ink); }
.bar-fill--neutral { background: #9a9b90; }
.context { margin-top: 12px; }
.brief dl, .group-count { display: grid; gap: 12px; margin-top: 10px; font-size: 13px; }
.brief dl div, .group-count div { display: flex; justify-content: space-between; align-items: center; gap: 12px; }
.brief dt, .group-count dt { color: var(--muted); }
.brief dd, .group-count dd { font-weight: 750; }
.quick .el-button { margin-top: 12px; }
.quick .el-button span span { margin-inline-start: 4px; }

.secondary-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 16px; }
.secondary-grid > .panel { min-height: 178px; }
table { width: 100%; border-collapse: collapse; margin-top: 8px; font-size: 13px; }
thead { background: var(--paper); color: var(--muted); }
th, td { padding: 7px 12px; text-align: left; }
tr > :last-child { text-align: right; white-space: nowrap; }
tbody tr + tr { border-top: 1px solid var(--paper); }
tbody th { overflow-wrap: anywhere; }
tbody td { font-weight: 750; }
.rank { display: inline-block; min-width: 21px; color: var(--muted); font-variant-numeric: tabular-nums; }
.group-count div { padding: 8px 12px; background: var(--paper); }
.group-count strong { font-size: 19px; }

@media (max-width: 1080px) {
  .hero-main { grid-template-columns: 1fr; align-content: center; gap: 9px; }
  .hero-heading { display: flex; flex-wrap: wrap; align-items: baseline; gap: 5px 8px; }
  .hero h2 { margin-top: 0; }
  .daily-panel .panel-heading { flex-wrap: wrap; }
  .bar-row { grid-template-columns: 110px minmax(0, 1fr); }
}
@media (max-width: 870px) {
  .detail-grid { grid-template-columns: 1fr; }
  .detail-side { grid-template-columns: minmax(0, 1.3fr) minmax(0, 1fr); grid-template-rows: auto; }
}
@media (max-width: 630px) {
  .dashboard { padding: 14px; }
  .heading { flex-wrap: wrap; }
  .hero { display: block; }
  .hero-photo { display: none; }
  .hero-main { padding: 14px; }
  .hero-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .secondary-grid { grid-template-columns: 1fr; }
  .secondary-grid > .panel { min-height: 126px; }
  .detail-side { grid-template-columns: 1fr; }
  .date-query :deep(.el-date-editor.el-input) { width: 125px; }
}
</style>
