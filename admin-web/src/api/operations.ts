import { request } from './client'
import type { Page } from './courses'

export type ActiveStatus = 0 | 1
export type CouponType = 1 | 2 | 3
export type ReviewStatus = 0 | 1 | 2
export type ReviewDecision = 1 | 2
export type PageParams = Record<string, string | number>

export interface CouponDraft {
  name: string
  type: CouponType
  thresholdAmount?: number
  discountAmount?: number
  discountRatio?: number
  totalNum: number
  perUserLimit: number
  validDays: number
  receiveEndTime?: string
  status: ActiveStatus
}

export interface CouponRow extends Omit<CouponDraft, 'thresholdAmount' | 'discountAmount' | 'discountRatio' | 'receiveEndTime'> {
  id: string
  thresholdAmount: number | null
  discountAmount: number | null
  discountRatio: number | null
  issuedNum: number
  usedNum: number
  remainStock: number
  version: number
}

export interface GoodsDraft {
  name: string
  costPoints: number
  couponId: string
  stock: number
  status: ActiveStatus
}

export interface GoodsRow extends Omit<GoodsDraft, 'couponId'> {
  id: string
  couponId: string | null
  couponName: string | null
  exchangedNum: number
}

export interface ReviewRow {
  id: string
  bookingId: string
  nickname: string | null
  courseName: string | null
  coachName: string | null
  rating: number
  content: string | null
  tags: string[]
  status: ReviewStatus
  riskFlag: boolean
  createTime: string
}

const page = <T>(url: string, token: string, params: PageParams, signal: AbortSignal) =>
  request<Page<T>>({ url: url + '/page', params, signal }, token)

export const couponApi = {
  page: (token: string, params: PageParams, signal: AbortSignal) => page<CouponRow>('/admin/coupon', token, params, signal),
  create: (token: string, data: CouponDraft) =>
    request<{ id: string; name: string; redisStockInit: boolean }>({ url: '/admin/coupon', method: 'POST', data }, token),
  status: (token: string, data: { id: string; status: ActiveStatus; version: number; reason?: string }) =>
    request<{ id: string; status: ActiveStatus; version: number; revokedStock: number }>({ url: '/admin/coupon/status', method: 'PUT', data }, token),
}

export const goodsApi = {
  page: (token: string, params: PageParams, signal: AbortSignal) => page<GoodsRow>('/admin/points-goods', token, params, signal),
  create: (token: string, data: GoodsDraft) =>
    request<{ id: string; name: string; costPoints: number; stock: number }>({ url: '/admin/points-goods', method: 'POST', data }, token),
  update: (token: string, data: { id: string; stock?: number; status?: ActiveStatus }) =>
    request<null>({ url: '/admin/points-goods', method: 'PUT', data }, token),
}

export const reviewApi = {
  page: (token: string, params: PageParams, signal: AbortSignal) => page<ReviewRow>('/admin/review', token, params, signal),
  status: (token: string, data: { id: string; status: ReviewDecision; reason?: string }) =>
    request<{ id: string; status: ReviewDecision }>({ url: '/admin/review/status', method: 'PUT', data }, token),
}
