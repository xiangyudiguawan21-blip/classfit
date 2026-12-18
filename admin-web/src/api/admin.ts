import { request } from './client'
import type { AdminInfo, LoginInput, LoginResult, Summary, TopCourses } from './types'

export const TOP_COURSE_DAYS = 30

export const adminApi = {
  login: (data: LoginInput) => request<LoginResult>({
    method: 'POST', url: '/admin/login', data,
  }),
  info: (token: string) => request<AdminInfo>({ url: '/admin/info' }, token),
  logout: (token: string) => request<null>({
    method: 'POST', url: '/admin/logout',
  }, token),
  summary: (token: string, date: string, signal: AbortSignal) => request<Summary>({
    url: '/admin/dashboard/summary', params: { date }, signal,
  }, token),
  topCourses: (token: string, signal: AbortSignal) => request<TopCourses>({
    url: '/admin/dashboard/top-courses',
    params: { days: TOP_COURSE_DAYS, limit: 10, sortBy: 'booking' },
    signal,
  }, token),
}
