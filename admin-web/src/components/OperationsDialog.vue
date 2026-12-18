<script setup lang="ts">
import { ElButton, ElDialog } from 'element-plus'

defineProps<{ title: string; submitLabel: string; busy: boolean; error: string }>()
defineEmits<{ close: []; submit: [] }>()
</script>

<template>
  <ElDialog :model-value="true" :title="title" class="governance-dialog" width="min(545px, calc(100vw - 24px))"
    :show-close="!busy" :close-on-click-modal="false" :close-on-press-escape="!busy" @update:model-value="$emit('close')">
    <form id="operations-dialog-form" class="edit-fields" novalidate @submit.prevent="$emit('submit')">
      <slot />
      <p v-if="error" class="wide notice" role="alert">{{ error }}</p>
    </form>
    <template #footer>
      <ElButton class="action" :disabled="busy" @click="$emit('close')">取消</ElButton>
      <ElButton class="action action--primary" native-type="submit" form="operations-dialog-form" :loading="busy">{{ submitLabel }}</ElButton>
    </template>
  </ElDialog>
</template>
