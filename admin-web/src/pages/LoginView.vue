<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElButton, ElInput } from 'element-plus'
import BrandMark from '../components/BrandMark.vue'
import { errorMessage } from '../api/client'
import { useMock } from '../config'
import { useSessionStore } from '../stores/session'

const session = useSessionStore()
const router = useRouter()
const phone = ref('')
const password = ref('')
const submitting = ref(false)
const error = ref('')

async function submit() {
  if (submitting.value) return
  session.notice = ''
  error.value = ''
  const account = phone.value.trim()
  if (!/^\d{11}$/.test(account)) {
    error.value = '请输入 11 位管理员手机号。'
    return
  }
  if (password.value.length < 6 || password.value.length > 32) {
    error.value = '请输入 6 至 32 位登录密码。'
    return
  }
  submitting.value = true
  try {
    await session.login({ phone: account, password: password.value })
    await router.replace({ name: 'dashboard' })
  } catch (failure) {
    error.value = errorMessage(failure)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <header class="login-header">
    <BrandMark />
    <span v-if="useMock" class="mock-label">Mock 模式</span>
  </header>

  <main class="login-main">
    <section class="login-card" aria-labelledby="login-title">
      <h1 id="login-title"><span class="slash" aria-hidden="true"></span>管理员登录</h1>
      <p class="intro">请使用已授权的管理员账号登录。</p>

      <form class="login-form" novalidate @submit.prevent="submit">
        <div class="field">
          <label for="admin-phone">管理员账号</label>
          <ElInput
            id="admin-phone" v-model="phone" type="tel" inputmode="numeric"
            autocomplete="username" placeholder="请输入管理员手机号" required
          />
        </div>
        <div class="field">
          <label for="admin-password">登录密码</label>
          <ElInput
            id="admin-password" v-model="password" type="password"
            autocomplete="current-password" placeholder="请输入登录密码" required
          />
        </div>
        <p v-if="error || session.notice" class="notice" role="alert">{{ error || session.notice }}</p>
        <ElButton class="action action--primary submit" native-type="submit" :loading="submitting">
          登录管理后台
        </ElButton>
      </form>

      <p class="login-note" v-if="useMock">Mock 管理员 18800000001，密码 MockFit123。所有数据均为示例。</p>
      <p class="login-note" v-else>后台与小程序使用独立会话。登录后按管理员权限展示可用菜单。</p>
    </section>
  </main>
</template>

<style scoped>
.login-header {
  min-height: 64px;
  padding: 0 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border: 1px solid var(--line);
  background: var(--surface);
}
.login-main { min-height: calc(100dvh - 64px); display: grid; place-items: center; padding: 24px 16px; }
.login-card {
  width: min(100%, 440px);
  padding: 20px;
  border: 1px solid var(--line);
  border-radius: 16px;
  background: var(--surface);
}
h1 { display: flex; align-items: center; gap: 5px; font-size: 23px; font-weight: 900; line-height: 1.35; }
.intro { margin-top: 15px; color: var(--muted); font-size: 13px; }
.login-form { display: grid; gap: 15px; margin-top: 13px; }
.field { display: grid; gap: 5px; }
.field label { font-size: 13px; font-weight: 750; }
.field :deep(.el-input) { font-size: 16px; }
.field :deep(.el-input__wrapper) { padding: 0 13px; min-height: 44px; }
.submit.el-button { width: 100%; height: 46px; margin: 1px 0 0; font-size: 16px; }
.login-note {
  margin-top: 16px;
  min-height: 44px;
  display: flex;
  align-items: center;
  border-radius: 8px;
  background: var(--paper);
  padding: 8px 12px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.4;
}
</style>
