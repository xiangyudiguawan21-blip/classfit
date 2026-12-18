import { request } from './client'
import { courseApi, type Page } from './courses'

export const scheduleLabels = ['未开售', '可约', '已约满', '已结束', '已取消'] as const
export type ScheduleStatus = 0 | 1 | 2 | 3 | 4
export type ScheduleTransition = 1 | 4

export interface ScheduleFields {
  coachId: string
  startTime: string
  endTime: string
  saleTime: string
  capacity: number
  price: number
}

export interface ScheduleRow extends ScheduleFields {
  id: string
  venueId: string
  venueName: string
  courseId: string
  courseName: string
  coachName: string
  bookedCount: number
  waitlistCount: number
  status: ScheduleStatus
  version: number
}

export interface ScheduleFilter {
  venueId?: string
  courseId?: string
  coachId?: string
  date?: string
  status?: ScheduleStatus
}

export interface ScheduleDraft extends ScheduleFields {
  venueId: string
  courseId: string
  status: 0 | 1
}

export interface ScheduleEdit extends Partial<ScheduleFields> {
  id: string
  version: number
}

export interface ScheduleStatusChange {
  id: string
  version: number
  status: ScheduleTransition
  reason?: string
}

interface ScheduleSaved {
  id: string
  status: ScheduleStatus
  capacity: number
  price: number
}

interface ScheduleUpdated {
  id: string
  version: number
  capacity: number
  remain: number
  redisStockSynced: boolean
  rescheduled: boolean
  oldStartTime?: string
  newStartTime?: string
  affectedPendingBookings?: number
  tightenedBookings?: number
}

interface ScheduleStatusResult {
  id: string
  version: number
  status: ScheduleStatus
  affectedBookings: number
  affectedWaitlists: number
  refundAmount: number
}

export interface ScheduleOptions {
  venues: { id: string; name: string; status: number }[]
  courses: { id: string; name: string; status: number; auditStatus: number }[]
  coaches: { id: string; name: string; status: number }[]
}

export async function allPages<T>(read: (page: number) => Promise<Page<T>>) {
  const first = await read(1)
  const records = [...first.records]
  for (let page = 2; page <= first.pages; page++) records.push(...(await read(page)).records)
  return records
}

export const schedulesApi = {
  page: (token: string, params: ScheduleFilter & { page: number; pageSize: number }, signal: AbortSignal) =>
    request<Page<ScheduleRow>>({ url: '/admin/schedule/page', params, signal }, token),
  create: (token: string, data: ScheduleDraft) =>
    request<ScheduleSaved>({ url: '/admin/schedule', method: 'POST', data }, token),
  edit: (token: string, data: ScheduleEdit) =>
    request<ScheduleUpdated>({ url: '/admin/schedule', method: 'PUT', data }, token),
  status: (token: string, data: ScheduleStatusChange) =>
    request<ScheduleStatusResult>({ url: '/admin/schedule/status', method: 'PUT', data }, token),
  async options(token: string, signal: AbortSignal): Promise<ScheduleOptions> {
    const [venues, courses, coaches] = await Promise.all([
      allPages((page) => request<Page<ScheduleOptions['venues'][number]>>({
        url: '/admin/venue/page', params: { page, pageSize: 100 }, signal,
      }, token)),
      allPages((page) => courseApi.page(token, { page, pageSize: 100 }, signal)),
      allPages((page) => request<Page<{ id: string; realName: string; status: number }>>({
        url: '/admin/coach/page', params: { page, pageSize: 100 }, signal,
      }, token)),
    ])
    return { venues, courses, coaches: coaches.map(({ realName, ...coach }) => ({ ...coach, name: realName })) }
  },
  async coachConflict(token: string, draft: ScheduleFields, excludedId: string | undefined, signal: AbortSignal) {
    const statuses = [0, 1, 2] as const
    const active = await Promise.all(statuses.map((status) => allPages((page) =>
      schedulesApi.page(token, { coachId: draft.coachId, status, page, pageSize: 100 }, signal))))
    return active.flat().find((row) =>
      row.id !== excludedId && row.startTime < draft.endTime && row.endTime > draft.startTime)
  },
}
