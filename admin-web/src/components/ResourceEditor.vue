<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElButton, ElDialog } from 'element-plus'
import type { Resource, ResourcePayload, ResourceRow } from '../api/resources'
import { resourceFields, resourceLabels } from '../resource-fields'

const props = defineProps<{ resource: Resource; row?: ResourceRow; busy: boolean; error: string }>()
const emit = defineEmits<{ close: []; save: [values: ResourcePayload] }>()
const fields = resourceFields[props.resource]
const source = props.row as (Record<string, unknown> | undefined)
const initial = Object.fromEntries(fields.map(({ key }) =>
  [key, source?.[key] == null ? '' : String(source[key])]))
const form = reactive<Record<string, string | number>>({ ...initial })
const mode = ref<'new' | 'link'>('new')
const phone = ref('')
const userId = ref('')
const password = ref('')
const status = ref(1)
const clearCover = ref(false)
const validation = ref('')
const label = resourceLabels[props.resource]
const title = computed(() => (props.row ? '编辑' : '新建') + label.title)

function save() {
  validation.value = ''
  const values: ResourcePayload = {}
  for (const field of fields) {
    const value = String(form[field.key]).trim()
    const coordinates = field.key === 'latitude' || field.key === 'longitude'
    if (field.required && !(props.row && coordinates) && !value) {
      validation.value = '请填写' + field.label + '。'
      return
    }
    if (props.row && value === initial[field.key]) continue
    if (value || (props.row && field.kind !== 'number' && field.kind !== 'gender')) {
      values[field.key] = field.kind === 'number' || field.kind === 'gender' ? Number(value) : value
    }
  }
  if (props.resource === 'venue') {
    if (('longitude' in values) !== ('latitude' in values)) {
      validation.value = '经度与纬度须成对填写。'
      return
    }
    if (clearCover.value) values.coverUrl = ''
  }
  if (!props.row) {
    values.status = status.value
    if (props.resource === 'coach') {
      if (mode.value === 'link') values.userId = userId.value.trim()
      else {
        values.phone = phone.value.trim()
        if (password.value.trim()) {
          if (password.value.trim().length < 6) {
            validation.value = '初始密码须为 6 至 32 位。'
            return
          }
          values.password = password.value.trim()
        }
      }
    }
  }
  if (Object.keys(values).length === 0) {
    validation.value = '请先修改要保存的信息。'
    return
  }
  emit('save', values)
}
</script>

<template>
  <ElDialog :model-value="true" :title="title" width="min(620px, calc(100vw - 24px))"
    :close-on-click-modal="false" :close-on-press-escape="!busy" :show-close="!busy" @update:model-value="emit('close')">
    <form id="resource-editor" class="edit-fields" autocomplete="off" @submit.prevent="save">
      <p v-if="row && resource === 'venue'" class="wide editor-note">分页未提供坐标、封面和介绍。这些字段留空时保留原值。</p>
      <p v-if="row && resource === 'coach'" class="wide editor-note">关联账号 ID {{ row.userId || '—' }}。简介留空时保留原值。</p>
      <template v-if="!row && resource === 'coach'">
        <label class="wide">账号来源
          <select aria-label="账号来源" v-model="mode" :disabled="busy">
            <option value="new">同步新建账号</option><option value="link">关联已有账号</option>
          </select>
        </label>
        <template v-if="mode === 'link'">
          <label class="wide">已有会员账号 ID
            <input v-model="userId" required pattern="[1-9][0-9]{0,18}" inputmode="numeric" :disabled="busy" />
          </label>
          <p class="wide editor-note">请核对账号 ID。提交后该账号将切换为教练角色。</p>
        </template>
        <template v-else>
          <label>新账号手机号<input v-model="phone" required pattern="1[3-9][0-9]{9}" inputmode="tel" maxlength="11" :disabled="busy" /></label>
          <label>初始密码<input v-model="password" type="password" autocomplete="new-password" maxlength="32" placeholder="留空由后端设置" :disabled="busy" /></label>
        </template>
      </template>
      <label v-for="field in fields" :key="field.key" :class="{ wide: field.kind === 'textarea' }">
        {{ field.label }}
        <select v-if="field.kind === 'gender'" :aria-label="field.label" v-model="form[field.key]" :disabled="busy">
          <option value="">未设置</option><option value="0">未知</option><option value="1">男</option><option value="2">女</option>
        </select>
        <textarea v-else-if="field.kind === 'textarea'" v-model="form[field.key]" rows="2" :maxlength="field.maxLength" :disabled="busy" />
        <input v-else v-model="form[field.key]" :type="field.kind === 'number' ? 'number' : 'text'"
          :min="field.min" :max="field.max" :step="field.step" :maxlength="field.maxLength" :disabled="busy || (field.key === 'coverUrl' && clearCover)"
          :required="field.required && (!row || (field.key !== 'latitude' && field.key !== 'longitude'))" />
      </label>
      <label v-if="row && resource === 'venue'" class="wide checkbox"><input v-model="clearCover" type="checkbox" :disabled="busy" />清空已有封面</label>
      <label v-if="!row">初始状态
        <select aria-label="初始状态" v-model="status" :disabled="busy"><option :value="1">{{ label.active }}</option><option :value="0">{{ label.inactive }}</option></select>
      </label>
      <p v-if="validation || error" class="wide notice" role="alert">{{ validation || error }}</p>
    </form>
    <template #footer>
      <ElButton class="action" :disabled="busy" @click="emit('close')">取消</ElButton>
      <ElButton class="action action--primary" native-type="submit" form="resource-editor" :loading="busy">保存</ElButton>
    </template>
  </ElDialog>
</template>

<style scoped>
textarea { width: 100%; padding: 7px 9px; border: 1px solid var(--line); border-radius: 7px; font: inherit; resize: vertical; }
.edit-fields .checkbox { display: flex; align-items: center; }
.edit-fields .checkbox input { width: auto; height: auto; }
</style>
