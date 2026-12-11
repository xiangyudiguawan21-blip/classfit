<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { House, User } from '@element-plus/icons-vue'
import { ElButton } from 'element-plus'
import { permissionError } from '../api/client'
import BrandMark from '../components/BrandMark.vue'
import DashboardOverview from '../components/DashboardOverview.vue'
import { useMock } from '../config'
import { useSessionStore } from '../stores/session'

const session = useSessionStore()
const router = useRouter()
const signingOut = ref(false)

async function signOut() {
  if (signingOut.value) return
  signingOut.value = true
  try {
    await session.logout()
    await router.replace({ name: 'login' })
  } finally {
    signingOut.value = false
  }
}
</script>

<template>
  <div class="admin-shell">
    <aside class="sidebar">
      <BrandMark stacked />
      <nav v-if="session.can('dashboard')" aria-label="后台导航">
        <p class="nav-heading"><House aria-hidden="true" />概览</p>
        <RouterLink :to="{ name: 'dashboard' }">概览看板</RouterLink>
      </nav>
    </aside>

    <div class="workspace">
      <header class="topbar">
        <p class="breadcrumb">
          <span>ClassFit 管理后台</span>
          <template v-if="session.can('dashboard')">
            <span aria-hidden="true">/</span><strong>概览 / 概览看板</strong>
          </template>
        </p>
        <div class="account">
          <span v-if="useMock" class="mock-label">Mock 模式</span>
          <span
            v-if="session.admin" class="account-name"
            :title="session.admin.phone + ' · 上次登录 ' + session.admin.lastLoginTime"
          >
            <img v-if="session.admin.avatarUrl" :src="session.admin.avatarUrl" alt="" />
            <User v-else aria-hidden="true" />
            {{ session.admin.nickname }}
          </span>
          <ElButton class="action" :loading="signingOut" @click="signOut">退出后台</ElButton>
        </div>
      </header>

      <DashboardOverview v-if="session.can('dashboard')" />
      <main v-else class="restricted">
        <h1>访问受限</h1>
        <p class="notice" role="alert">{{ permissionError }}</p>
      </main>
    </div>
  </div>
</template>

<style scoped>
.admin-shell { display: grid; grid-template-columns: 224px minmax(0, 1fr); min-height: 100dvh; }
.sidebar { border-right: 1px solid var(--line); background: var(--surface); padding: 12px 16px; }
nav { margin-top: 10px; font-size: 13px; }
.nav-heading { display: flex; align-items: center; gap: 9px; font-weight: 750; color: var(--muted); }
.nav-heading svg, .account-name svg { width: 15px; height: 15px; flex: none; }
nav a {
  display: block;
  background: var(--accent);
  padding: 4px 12px;
  border-radius: 8px;
  margin-top: 3px;
  text-decoration: none;
  font-weight: 750;
}
nav a:hover { background: var(--accent-hover); }
.topbar {
  min-height: 64px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  padding: 8px 20px;
  border-bottom: 1px solid var(--line);
  background: var(--surface);
  font-size: 13px;
}
.breadcrumb, .account, .account-name { display: flex; align-items: center; gap: 10px; }
.breadcrumb { color: var(--muted); }
.breadcrumb strong { color: var(--ink); }
.account { flex-wrap: wrap; }
.account-name { gap: 5px; }
.account-name img { width: 22px; height: 22px; object-fit: cover; border-radius: 50%; }
.restricted { display: grid; justify-items: start; gap: 14px; padding: 20px; }

@media (max-width: 900px) { .admin-shell { grid-template-columns: 162px minmax(0, 1fr); } }
@media (max-width: 700px) {
  .admin-shell { display: block; }
  .sidebar { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; border: 0; border-bottom: 1px solid var(--line); }
  nav { margin: 0; }
  nav a { margin: 0; }
  .nav-heading, .breadcrumb > span:first-child, .breadcrumb > span[aria-hidden] { display: none; }
  .topbar { padding-inline: 16px; }
}
@media (max-width: 480px) { .breadcrumb { display: none; } }
</style>
