<script setup lang="ts">
import { onMounted, onUnmounted, reactive, ref } from 'vue'
import { ElButton, ElDialog, ElInput } from 'element-plus'
import { ApiError } from '../api/client'
import { courseApi, type CourseRecord, type CourseWrite } from '../api/courses'
import { useSessionStore } from '../stores/session'

const props = defineProps<{ row?: CourseRecord; saving: boolean; error: string }>()
const emit = defineEmits<{ close: []; stale: []; submit: [draft: Partial<CourseWrite>] }>()
const session = useSessionStore()
const controller = new AbortController()
const types = ['瑜伽', '搏击', '舞蹈', '力量', '单车', '普拉提', '其他']
const levels = ['入门', '进阶', '高级']
const row = props.row
const form = reactive({
  name: row?.name ?? '', type: row?.type ?? 1, difficulty: row?.difficulty ?? 1,
  durationMinutes: row?.durationMinutes ?? 45,
  calories: '', coverUrl: '', description: '',
})
const extraFields = ['calories', 'coverUrl', 'description'] as const
const known = reactive({ calories: !row, coverUrl: !row, description: !row })
const initial = { calories: '', coverUrl: '', description: '' }
const loading = ref(Boolean(row))
const extraMissing = ref(false)

async function lookup() {
  const token = session.token
  if (!row || !token) return
  loading.value = true
  extraMissing.value = false
  try {
    const match = await courseApi.auditDetails(token, row, controller.signal)
    if (controller.signal.aborted) return
    if (match && match.version !== row.version) {
      emit('stale')
      return
    }
    for (const key of extraFields) {
      if (match && Object.hasOwn(match, key) && match[key] !== undefined) {
        form[key] = initial[key] = String(match[key] ?? '')
        known[key] = true
      }
    }
    extraMissing.value = extraFields.some((key) => !known[key])
  } catch (error) {
    if (!controller.signal.aborted && (!(error instanceof ApiError) || error.code !== 1001)) extraMissing.value = true
  } finally {
    loading.value = false
  }
}

function submit() {
  if (loading.value || props.saving) return
  const { name, type, difficulty, durationMinutes, calories, coverUrl, description } = form
  const draft: Partial<CourseWrite> = {}
  const trimmedName = name.trim()
  if (!row || trimmedName !== row.name) draft.name = trimmedName
  if (!row || type !== row.type) draft.type = type
  if (!row || difficulty !== row.difficulty) draft.difficulty = difficulty
  if (!row || Number(durationMinutes) !== row.durationMinutes) draft.durationMinutes = Number(durationMinutes)
  if (known.calories && calories !== '' && calories !== initial.calories) draft.calories = Number(calories)
  if (known.coverUrl && coverUrl !== initial.coverUrl) draft.coverUrl = coverUrl.trim()
  if (known.description && description !== initial.description) draft.description = description.trim()
  emit('submit', draft)
}

onMounted(lookup)
onUnmounted(() => controller.abort())
</script>

<template>
  <ElDialog :model-value="true" :title="row ? '编辑课程' : '新建课程'" width="min(600px, calc(100vw - 28px))"
    align-center :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving" @update:model-value="emit('close')">
    <form id="course-edit-form" class="edit-fields" @submit.prevent="submit">
      <label class="wide">课程名称<input v-model="form.name" maxlength="100" required :disabled="saving" /></label>
      <label>课程类型
        <select v-model="form.type" :disabled="saving"><option v-for="(name, index) in types" :key="name" :value="index + 1">{{ name }}</option></select>
      </label>
      <label>难度
        <select v-model="form.difficulty" :disabled="saving"><option v-for="(name, index) in levels" :key="name" :value="index + 1">{{ name }}</option></select>
      </label>
      <label>时长（分钟）<input v-model="form.durationMinutes" type="number" min="15" max="180" required :disabled="saving" /></label>
      <label>热量（千卡）<input v-model="form.calories" type="number" min="0" max="2000" :disabled="saving || !known.calories" /></label>
      <label class="wide">封面链接<ElInput v-model="form.coverUrl" maxlength="255" :disabled="saving || !known.coverUrl" /></label>
      <label class="wide">课程简介<ElInput v-model="form.description" type="textarea" :rows="3" maxlength="2000" :disabled="saving || !known.description" /></label>
      <p v-if="!row" class="wide editor-note">新建课程默认未上架，可在课程列表中另行上架。</p>
      <p v-if="loading" class="wide editor-note" role="status">正在读取课程资料…</p>
      <div v-else-if="extraMissing" class="wide notice">
        部分资料未能读取，灰置字段会保留原值。
        <ElButton class="action" :disabled="saving" @click="lookup">重试读取</ElButton>
      </div>
      <p v-if="error" class="wide notice" role="alert">{{ error }}</p>
    </form>
    <template #footer>
      <ElButton class="action" :disabled="saving" @click="emit('close')">关闭</ElButton>
      <ElButton class="action action--primary" form="course-edit-form" native-type="submit" :loading="saving" :disabled="loading">保存课程</ElButton>
    </template>
  </ElDialog>
</template>
