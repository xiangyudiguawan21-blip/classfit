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

const resourceView = () => import('./pages/ResourcesView.vue')
const pages = {
  knowledge: { path: '/knowledge', component: () => import('./pages/KnowledgeView.vue') },
  risk: { path: '/risk', component: () => import('./pages/RiskView.vue') },
  coupons: { path: '/coupons', component: () => import('./pages/CouponsView.vue') },
  'points-goods': { path: '/points-goods', component: () => import('./pages/PointsGoodsView.vue') },
  reviews: { path: '/reviews', component: () => import('./pages/ReviewsView.vue') },
  'cancel-rules': { path: '/cancel-rules', component: () => import('./pages/CancelRulesView.vue') },
  members: { path: '/members', component: () => import('./pages/MembersView.vue') },
  venues: { path: '/venues', component: resourceView, props: { resource: 'venue' } },
  coaches: { path: '/coaches', component: resourceView, props: { resource: 'coach' } },
  bookings: { path: '/bookings', component: () => import('./pages/BookingsView.vue') },
  schedules: { path: '/schedules', component: () => import('./pages/SchedulesView.vue') },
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
          {
            path: '/bookings/:id(\\d+)',
            name: 'booking-detail',
            component: () => import('./pages/BookingDetail.vue'),
            meta: { permission: 'booking', breadcrumb: '交易售后 / 预约查询 / 预约与退款详情' },
          },
          {
            path: '/knowledge/new',
            name: 'knowledge-new',
            component: () => import('./pages/KnowledgeEditor.vue'),
            meta: { permission: 'knowledge', breadcrumb: '内容 / 知识库 / 知识编辑与导入' },
          },
          {
            path: '/knowledge/:id(\\d+)/edit',
            name: 'knowledge-edit',
            component: () => import('./pages/KnowledgeEditor.vue'),
            meta: { permission: 'knowledge', breadcrumb: '内容 / 知识库 / 知识编辑与导入' },
          },
          ...navigation.flatMap((group) => group.entries.map((entry) => ({
            ...pages[entry.name],
            name: entry.name,
            meta: { permission: entry.permission, breadcrumb: group.label + ' / ' + entry.label },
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
  for (const group of navigation) {
    const entry = group.entries.find((item) => session.can(item.permission))
    if (entry) return { name: entry.name }
  }
  return { name: 'dashboard' }
}
