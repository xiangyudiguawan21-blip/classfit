import { createRouter, createWebHistory } from 'vue-router'
import type { Pinia } from 'pinia'
import { useSessionStore } from './stores/session'

export function createAdminRouter(pinia: Pinia) {
  const session = useSessionStore(pinia)
  const router = createRouter({
    history: createWebHistory(),
    routes: [
      { path: '/login', name: 'login', component: () => import('./pages/LoginView.vue') },
      { path: '/dashboard', name: 'dashboard', component: () => import('./pages/DashboardView.vue') },
      { path: '/:pathMatch(.*)*', redirect: { name: 'dashboard' } },
    ],
  })

  router.beforeEach(async (to) => {
    await session.ensureVerified()
    if (to.name !== 'login' && !session.authenticated) return { name: 'login' }
    if (to.name === 'login' && session.authenticated) return { name: 'dashboard' }
  })

  return router
}
