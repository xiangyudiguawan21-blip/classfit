import { request } from './client'

export type AuditStatus = 0 | 1 | 2 | 3
export type PublishStatus = 0 | 1

export interface CourseRecord {
  id: string
  name: string
  type: number
  difficulty: number
  durationMinutes: number
  auditStatus: AuditStatus
  status: PublishStatus
  auditRemark: string | null
  coachId: string
  coachName: string | null
  publishTime: string | null
  version: number
}

export interface AuditRecord extends CourseRecord {
  description?: string | null
  coverUrl?: string | null
  calories?: number | null
  submitTime: string | null
  auditTime: string | null
}

export interface CourseWrite {
  name: string
  type: number
  difficulty: number
  durationMinutes: number
  calories?: number
  coverUrl?: string
  description?: string
}

export interface Page<T> {
  total: number
  pages: number
  records: T[]
}

interface PageQuery {
  keyword?: string
  page: number
  pageSize: number
}

interface AuditDecision {
  courseId: string
  auditStatus: 2 | 3
  remark?: string
  version: number
}

interface AuditResult {
  courseId: string
  auditStatus: AuditStatus
  status: PublishStatus
  auditRemark: string
  auditTime: string
  publishTime: string | null
  version: number
}

interface PublicationChange {
  id: string
  status: PublishStatus
  reason?: string
}

interface PublicationResult {
  id: string
  status: PublishStatus
  affectedSchedules: number
}

export const courseApi = {
  page: (token: string, params: PageQuery & { status?: PublishStatus }, signal: AbortSignal) =>
    request<Page<CourseRecord>>({ url: '/admin/course/page', params, signal }, token),
  auditPage: (token: string, params: PageQuery & { auditStatus?: AuditStatus }, signal: AbortSignal) =>
    request<Page<AuditRecord>>({ url: '/admin/course/audit/page', params, signal }, token),
  async auditDetails(token: string, row: CourseRecord, signal: AbortSignal) {
    let page = 1
    let pages: number
    do {
      const result = await courseApi.auditPage(token, {
        auditStatus: row.auditStatus, keyword: row.name.trim().slice(0, 50) || undefined, page, pageSize: 100,
      }, signal)
      const match = result.records.find((entry) => entry.id === row.id)
      if (match) return match
      pages = result.pages
    } while (++page <= pages)
    return undefined
  },
  create: (token: string, data: CourseWrite) =>
    request<{ id: string; status: PublishStatus }>({ url: '/admin/course', method: 'POST', data: { ...data, status: 0 } }, token),
  edit: (token: string, data: Partial<CourseWrite> & { id: string; version: number }) =>
    request<{ id: string; version: number }>({ url: '/admin/course', method: 'PUT', data }, token),
  audit: (token: string, data: AuditDecision) =>
    request<AuditResult>({ method: 'PUT', url: '/admin/course/audit', data }, token),
  publish: (token: string, data: PublicationChange) =>
    request<PublicationResult>({ method: 'PUT', url: '/admin/course/status', data }, token),
}
