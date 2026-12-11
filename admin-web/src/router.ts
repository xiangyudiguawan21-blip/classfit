import { createRouter, createWebHistory } from 'vue-router'
import type { Pinia } from 'pinia'
import { navigation } from './navigation'
import { useSessionStore } from './stores/session'

declare module 'vue-router' {
  interface RouteMeta {
    permission?: string
    breadcrumb?: string
  }
}

const pages = {
  dashboard: { path: '/dashboard', component: () => import('./components/DashboardOverview.vue') },
  courses: { path: '/courses', component: () => import('./pages/CoursesView.vue'), props: { mode: 'manage' } },
  'course-audit': { path: '/courses/audit', component: () => import('./pages/CoursesView.vue'), props: { mode: 'audit' } },
}

export function createAdminRouter(pinia: Pinia) {
  const session = useSessionStore(pinia)
  const router = createRouter({
    history: createWebHistory(),
    routes: [
      { path: '/login', name: 'login', component: () => import('./pages/LoginView.vue') },
      {
        path: '/',
        component: () => import('./components/AdminLayout.vue'),
        children: [
          { path: '', redirect: { name: 'dashboard' } },
          ...navigation.flatMap((group) => group.entries.map((entry) => ({
            ...pages[entry.name],
            name: entry.name,
            meta: { permission: group.permission, breadcrumb: group.label + ' / ' + entry.label },
          }))),
        ],
      },
      { path: '/:pathMatch(.*)*', redirect: { name: 'dashboard' } },
    ],
  })

  router.beforeEach(async (to) => {
    await session.ensureVerified()
    if (to.name !== 'login' && !session.authenticated) return { name: 'login' }
    if (to.name === 'login' && session.authenticated) return adminHome(session)
  })

  return router
}

export function adminHome(session: ReturnType<typeof useSessionStore>) {
  const first = navigation.find((group) => session.can(group.permission))
  return { name: first?.entries[0].name ?? 'dashboard' }
}
