<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { adminHome } from '../router'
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
    await router.replace(adminHome(session))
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
.login-form { display: grid; gap: 15px; margin-top: 20px; }
.field { display: grid; gap: 5px; }
.field label { font-size: 13px; font-weight: 750; }
.field :deep(.el-input) { font-size: 16px; }
.field :deep(.el-input__wrapper) { padding: 0 13px; min-height: 44px; }
.submit.el-button { width: 100%; height: 46px; margin: 1px 0 0; font-size: 16px; }
</style>
