import { request } from './client'
import type { Page } from './courses'

export interface CancelRule {
  id?: string
  name: string
  hoursBefore: number
  feeRatio: number
  deductCredits: boolean
  enabled: boolean
  sort: number
}

export interface RuleListing {
  list: (CancelRule & { id: string })[]
  updatedAt: string | null
}

export const rulesApi = {
  list: (token: string, signal?: AbortSignal) =>
    request<RuleListing>({ url: '/admin/cancel-rule/list', signal }, token),
  replace: (token: string, rules: CancelRule[]) =>
    request<{ saved: number; enabledCount: number; effectiveTime: string }>({
      url: '/admin/cancel-rule', method: 'PUT', data: { rules },
    }, token),
}

export interface MemberStatus {
  id: string
  status: 0 | 1
  freezeUntil?: string | null
  reason: string
}

export interface MemberRow extends Omit<MemberStatus, 'reason'> {
  nickname: string | null
  phone: string | null
  role: 0 | 1 | 2
  creditScore: number | null
  bookingCount: number
  noShowCount: number
}

export interface MemberQuery {
  keyword?: string
  role?: number
  status?: number
  page: number
  pageSize: number
}

export const membersApi = {
  page: (token: string, params: MemberQuery, signal: AbortSignal) =>
    request<Page<MemberRow>>({ url: '/admin/user/page', params, signal }, token),
  status: (token: string, data: MemberStatus) =>
    request<Pick<MemberRow, 'id' | 'status' | 'freezeUntil' | 'creditScore'>>({
      url: '/admin/user/status', method: 'PUT', data,
    }, token),
}
