<script setup lang="ts">
import { ref } from 'vue'
import { ElButton, ElDialog, ElInput } from 'element-plus'
import type { ScheduleRow, ScheduleTransition } from '../api/schedules'

const props = defineProps<{ row: ScheduleRow; status: ScheduleTransition; error: string; saving: boolean }>()
const emit = defineEmits<{ close: []; submit: [reason: string] }>()
const reason = ref('')
const confirmation = ref(false)
const prompt = ref('')

function submit() {
  if (props.status === 4) {
    if (!reason.value.trim()) {
      prompt.value = '请输入整场取消原因。'
      return
    }
    if (!confirmation.value) {
      confirmation.value = true
      prompt.value = ''
      return
    }
  }
  emit('submit', reason.value.trim())
}
</script>

<template>
  <ElDialog :model-value="true" :title="status === 4 ? '整场取消' : '恢复可约'" width="min(500px, calc(100vw - 28px))"
    align-center :close-on-click-modal="false" :show-close="!saving" :close-on-press-escape="!saving" @update:model-value="emit('close')">
    <form id="schedule-status" class="edit-fields" @submit.prevent="submit">
      <p class="wide editor-note">{{ row.courseName }} · {{ row.startTime }} · 场次 {{ row.id }}</p>
      <template v-if="status === 4">
        <p class="wide">整场取消将取消相关预约、使候补过期，并按系统规则处理退款。</p>
        <label v-if="!confirmation" class="wide" for="cancel-reason">取消原因（必填）
          <ElInput id="cancel-reason" v-model="reason" type="textarea" :maxlength="200" :rows="3" @input="prompt = ''" />
        </label>
        <p v-else class="wide">请再次确认整场取消。原因为「{{ reason.trim() }}」。</p>
      </template>
      <p v-else class="wide">恢复后可重新发起预约和候补。此前取消的预约和候补需重新发起。</p>
      <p v-if="prompt || error" class="wide notice" role="alert">{{ prompt || error }}</p>
    </form>
    <template #footer>
      <ElButton v-if="confirmation" class="action" :disabled="saving" @click="confirmation = false">返回修改</ElButton>
      <ElButton class="action" :disabled="saving" @click="emit('close')">关闭</ElButton>
      <ElButton class="action action--primary" form="schedule-status" native-type="submit" :loading="saving">
        {{ status === 1 ? '确认恢复可约' : confirmation ? '确认整场取消' : '下一步' }}
      </ElButton>
    </template>
  </ElDialog>
</template>
