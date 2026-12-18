<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { User } from '@element-plus/icons-vue'
import { ElButton } from 'element-plus'
import { permissionError } from '../api/client'
import BrandMark from './BrandMark.vue'
import { navigation } from '../navigation'
import { useMock } from '../config'
import { useSessionStore } from '../stores/session'

const session = useSessionStore()
const router = useRouter()
const route = useRoute()
const signingOut = ref(false)
const allowed = computed(() => Boolean(route.meta.permission && session.can(route.meta.permission)))
const groups = computed(() => navigation.map((group) => ({
  ...group,
  entries: group.entries.filter((entry) => session.can(entry.permission)),
})).filter((group) => group.entries.length > 0))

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
      <nav v-if="groups.length" aria-label="后台导航">
        <section v-for="group in groups" :key="group.label">
          <p class="nav-heading"><component :is="group.icon" aria-hidden="true" />{{ group.label }}</p>
          <RouterLink v-for="entry in group.entries" :key="entry.name" :to="{ name: entry.name }"
            :class="{ 'router-link-exact-active': (entry.name === 'bookings' && route.name === 'booking-detail') || (entry.name === 'knowledge' && route.path.startsWith('/knowledge/')) }">
            {{ entry.label }}
          </RouterLink>
        </section>
      </nav>
    </aside>

    <div class="workspace">
      <header class="topbar">
        <p class="breadcrumb">
          <span>ClassFit 管理后台</span>
          <template v-if="allowed">
            <span aria-hidden="true">/</span><strong>{{ route.meta.breadcrumb }}</strong>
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

      <RouterView v-if="allowed" :key="route.path" />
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
  padding: 4px 12px;
  border-radius: 8px;
  margin-top: 3px;
  text-decoration: none;
}
nav section + section { margin-top: 12px; }
nav a:hover { background: var(--paper); }
nav a.router-link-exact-active { background: var(--accent); font-weight: 750; }
nav a.router-link-exact-active:hover { background: var(--accent-hover); }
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
  nav { display: flex; flex-wrap: wrap; gap: 4px; margin: 0; }
  nav section { display: flex; flex-wrap: wrap; gap: 4px; }
  nav section + section { margin-top: 0; }
  nav a { margin: 0; white-space: nowrap; }
  .nav-heading, .breadcrumb > span:first-child, .breadcrumb > span[aria-hidden] { display: none; }
  .topbar { padding-inline: 16px; }
}
@media (max-width: 480px) { .breadcrumb { display: none; } }
</style>
