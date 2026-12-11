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
  description: string | null
  submitTime: string | null
  auditTime: string | null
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
  audit: (token: string, data: AuditDecision) =>
    request<AuditResult>({ method: 'PUT', url: '/admin/course/audit', data }, token),
  publish: (token: string, data: PublicationChange) =>
    request<PublicationResult>({ method: 'PUT', url: '/admin/course/status', data }, token),
}
