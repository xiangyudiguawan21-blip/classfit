<script setup lang="ts">
import { computed, reactive } from 'vue'
import { ElButton, ElDialog } from 'element-plus'
import type { ScheduleDraft, ScheduleOptions, ScheduleRow } from '../api/schedules'
import { scheduledTime } from '../schedule-time'

const props = defineProps<{ row?: ScheduleRow; options: ScheduleOptions; saving: boolean; error: string }>()
const emit = defineEmits<{ close: []; submit: [draft: ScheduleDraft] }>()
const row = props.row
const inputDate = (value?: string) => value?.replace(' ', 'T') ?? ''
const form = reactive({
  venueId: row?.venueId ?? '', courseId: row?.courseId ?? '', coachId: row?.coachId ?? '',
  startTime: inputDate(row?.startTime), endTime: inputDate(row?.endTime), saleTime: inputDate(row?.saleTime),
  capacity: String(row?.capacity ?? 20), price: row ? String(row.price) : '',
  status: 0 as 0 | 1,
})
const venues = computed(() => props.options.venues.filter((item) => item.status === 1))
const coaches = computed(() => props.options.coaches.filter((item) => item.status === 1))
const courses = computed(() => props.options.courses.filter((item) => item.status === 1 && item.auditStatus === 2))

const keepCurrentCoach = computed(() => row && !coaches.value.some((item) => item.id === row.coachId))

function submit() {
  const draft: ScheduleDraft = {
    venueId: form.venueId, courseId: form.courseId, coachId: form.coachId,
    startTime: scheduledTime(form.startTime), endTime: scheduledTime(form.endTime), saleTime: scheduledTime(form.saleTime),
    capacity: Number(form.capacity), price: /^\d+(?:\.\d{1,2})?$/.test(form.price) ? Number(form.price) : NaN,
    status: form.status,
  }
  emit('submit', draft)
}

const timeFields = [
  { key: 'saleTime', name: '开售时间' },
  { key: 'startTime', name: '开课时间' },
  { key: 'endTime', name: '下课时间' },
] as const
</script>

<template>
  <ElDialog :model-value="true" :title="row ? '编辑场次' : '新建排课'" width="min(620px, calc(100vw - 28px))"
    align-center :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving" @update:model-value="emit('close')">
    <form id="schedule-form" class="edit-fields" @submit.prevent="submit">
      <template v-if="!row">
        <label>场馆
          <select aria-label="场馆" v-model="form.venueId" required :disabled="saving"><option value="" disabled>选择营业场馆</option>
            <option v-for="item in venues" :key="item.id" :value="item.id">{{ item.name }}</option>
          </select>
        </label>
        <label>课程
          <select aria-label="课程" v-model="form.courseId" required :disabled="saving"><option value="" disabled>选择已通过且已上架课程</option>
            <option v-for="item in courses" :key="item.id" :value="item.id">{{ item.name }}</option>
          </select>
        </label>
      </template>
      <p v-else class="wide editor-note">{{ row.courseName }} · {{ row.venueName }} · 场次 {{ row.id }}</p>
      <label>教练
        <select aria-label="教练" v-model="form.coachId" required :disabled="saving"><option value="" disabled>选择在岗教练</option>
          <option v-if="row && keepCurrentCoach" :value="row.coachId">{{ row.coachName }}（当前教练）</option>
          <option v-for="item in coaches" :key="item.id" :value="item.id">{{ item.name }}</option>
        </select>
      </label>
      <label v-if="!row">开售方式
        <select aria-label="开售方式" v-model="form.status" :disabled="saving"><option :value="0">按开售时间</option><option :value="1">立即可约</option></select>
      </label>
      <label v-for="field in timeFields" :key="field.key">{{ field.name }}
        <input v-model="form[field.key]" type="datetime-local" step="1" required :disabled="saving" />
      </label>
      <label>容量
        <input v-model="form.capacity" type="number" :min="Math.max(1, row?.bookedCount ?? 0)" max="200" step="1" required :disabled="saving" />
      </label>
      <label>场次单价（元）
        <input v-model="form.price" type="text" inputmode="decimal" placeholder="0.00" required :disabled="saving" />
      </label>
      <p class="wide editor-note">时间统一使用北京时间。场次单价变更适用于后续新订单。</p>
      <p v-if="error" class="wide notice" role="alert">{{ error }}</p>
    </form>
    <template #footer>
      <ElButton class="action" :disabled="saving" @click="emit('close')">关闭</ElButton>
      <ElButton class="action action--primary" form="schedule-form" native-type="submit" :loading="saving">保存场次</ElButton>
    </template>
  </ElDialog>
</template>
