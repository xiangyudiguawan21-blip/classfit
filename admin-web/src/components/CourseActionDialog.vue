<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElButton, ElDialog, ElInput } from 'element-plus'
import type { AuditRecord, CourseRecord } from '../api/courses'
import CourseTag from './CourseTag.vue'

export type CourseAction =
  | { kind: 'audit' | 'detail'; course: AuditRecord }
  | { kind: 'publish' | 'unpublish'; course: CourseRecord }

const props = defineProps<{ action: CourseAction; saving: boolean; error: string }>()
const emit = defineEmits<{ close: []; submit: [result: 2 | 3, text: string] }>()
const result = ref<2 | 3>(2)
const text = ref('')
const invalid = ref(false)
const courseTypes = ['瑜伽', '搏击', '舞蹈', '力量', '单车', '普拉提', '其他']
const levels = ['入门', '进阶', '高级']
const title = computed(() => ({
  audit: '审核课程', detail: '课程审核详情', publish: '确认上架', unpublish: '确认下架',
})[props.action.kind])
const submitLabel = computed(() => {
  if (props.action.kind === 'audit') return result.value === 3 ? '确认驳回' : '确认通过'
  return title.value
})

function submit() {
  const trimmed = text.value.trim()
  invalid.value = props.action.kind === 'audit' && result.value === 3 && trimmed.length === 0
  if (!invalid.value) emit('submit', result.value, trimmed)
}
</script>

<template>
  <ElDialog
    :model-value="true" :title="title" width="min(520px, calc(100vw - 32px))"
    align-center :close-on-click-modal="false" :show-close="!saving"
    :close-on-press-escape="!saving" @update:model-value="emit('close')"
  >
    <div class="course-context">
      <strong>{{ action.course.name }}</strong>
      <div class="course-meta">
        <span>{{ courseTypes[action.course.type - 1] ?? '—' }} / {{ levels[action.course.difficulty - 1] ?? '—' }} / {{ action.course.durationMinutes }} 分钟</span>
        <span>{{ action.course.coachName || (action.course.coachId === '0' ? '平台课程' : '—') }}</span>
      </div>
      <div class="course-meta">
        <CourseTag kind="audit" :status="action.course.auditStatus" />
        <CourseTag kind="publication" :status="action.course.status" />
      </div>
    </div>

    <template v-if="action.kind === 'audit' || action.kind === 'detail'">
      <div class="audit-context">
        <p>课程介绍</p>
        <p class="long-copy">{{ action.course.description || '暂无课程介绍。' }}</p>
        <p v-if="action.course.auditRemark" class="long-copy">审核意见 · {{ action.course.auditRemark }}</p>
      </div>
    </template>

    <form v-if="action.kind !== 'detail'" id="course-action-form" class="course-action-form" @submit.prevent="submit">
      <template v-if="action.kind === 'audit'">
        <fieldset :disabled="saving" class="decision">
          <legend>审核结果</legend>
          <label><input v-model="result" type="radio" name="decision" :value="2" @change="invalid = false" /> 通过</label>
          <label><input v-model="result" type="radio" name="decision" :value="3" @change="invalid = false" /> 驳回</label>
        </fieldset>
        <p v-if="result === 2" class="muted">审核通过后课程仍处于未上架状态。可前往课程管理单独上架。</p>
        <label for="course-action-note">{{ result === 3 ? '驳回原因（必填）' : '审核意见（选填）' }}</label>
        <ElInput id="course-action-note" v-model="text" type="textarea" :rows="3" :maxlength="255" :disabled="saving" @input="invalid = false" />
        <p v-if="invalid" class="notice" role="alert">请填写驳回原因。</p>
      </template>
      <p v-else-if="action.kind === 'publish'">确认后该课程将在会员端课程库中显示。</p>
      <template v-else>
        <p>下架后课程将从会员端课程库移除。未开售场次会取消，已有预约保留。</p>
        <label for="course-action-note">下架原因（选填）</label>
        <ElInput id="course-action-note" v-model="text" type="textarea" :rows="3" :maxlength="100" :disabled="saving" />
      </template>
      <p v-if="error" class="notice" role="alert">{{ error }}</p>
    </form>
    <template #footer>
      <ElButton class="action" :disabled="saving" @click="emit('close')">{{ action.kind === 'detail' ? '关闭' : '取消' }}</ElButton>
      <ElButton
        v-if="action.kind !== 'detail'"
        class="action action--primary" native-type="submit" form="course-action-form" :loading="saving"
      >{{ submitLabel }}</ElButton>
    </template>
  </ElDialog>
</template>

<style scoped>
.course-context { display: grid; gap: 5px; padding: 12px 14px; border-radius: 8px; background: var(--paper); overflow-wrap: anywhere; }
.course-context strong { color: var(--ink); font-size: 15px; }
.course-meta { display: flex; align-items: center; flex-wrap: wrap; gap: 6px 10px; color: var(--muted); }
.audit-context { border-bottom: 1px solid var(--line); padding: 12px 0; }
.audit-context p:first-child, label, legend { font-weight: 700; color: var(--ink); }
.long-copy { white-space: pre-wrap; overflow-wrap: anywhere; margin-top: 3px; }
.course-action-form { display: grid; gap: 8px; margin-top: 14px; }
.course-action-form > p { line-height: 1.6; }
.decision { display: flex; flex-wrap: wrap; gap: 8px 18px; margin: 0; padding: 0; border: 0; }
.decision input { accent-color: var(--focus); }
.muted { color: var(--muted); }
</style>
