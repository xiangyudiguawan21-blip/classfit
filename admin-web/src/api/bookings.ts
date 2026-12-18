import { request } from './client'
import type { Page } from './courses'

export const statuses = ['待支付', '已确认', '已取消', '已完成', '已爽约', '退款中', '已退款']
export const tones = ['pending', 'good', 'neutral', 'good', 'bad', 'pending', 'neutral'] as const
export const refundStates = ['退款中', '已退款', '退款失败']
export const money = (value?: number | null) => value == null ? '—' : '¥' + value.toFixed(2)

interface Booking {
  id: string
  orderNo: string
  status: number
  payAmount: number
  createTime: string
  checkinTime: string | null
}

export interface BookingRow extends Booking {
  nickname: string
  phone: string
  scheduleId: string
  courseName: string
  startTime: string
  coachName: string
  venueName: string
  refundStatus?: number | null
}

export interface BookingDetail extends Booking {
  user: { id: string; nickname: string; phone: string; creditScore: number }
  schedule: Pick<BookingRow, 'courseName' | 'startTime' | 'coachName' | 'venueName'> & { id: string; endTime: string }
  totalAmount: number
  discountAmount: number
  cardId: string | null
  userCouponId: string | null
  checkinCode: string | null
  checkinType: number | null
  checkinBy: string | null
  checkinReason: string | null
  cancelTime: string | null
  cancelPenalty: number
  liabilityType: number
  cancelRuleSnapshot: { hoursBefore: number; feeRatio: number; deductCredits: number }[] | null
  payment: { orderNo: string; amount: number; status: number; channel: number; payTime: string; refundAmount: number } | null
  refund: { refundNo: string; amount: number; status: number; reason: string; applyTime: string; refundTime: string | null } | null
  operationLogs?: { action: string; operatorName: string; createTime: string }[]
}

export interface RefundRequest {
  amount: number
  reason: string
}

export interface Receipt {
  refundNo: string
  refundAmount: number
  refundCredits: number
  couponReturned: boolean
  status: number
  bookingStatus: number
}

export { refundLimit } from '../refund-limit'

export const bookingsApi = {
  page: (token: string, params: Record<string, string | number>, signal: AbortSignal) =>
    request<Page<BookingRow>>({ url: '/admin/booking/page', params, signal, adapter: 'fetch', fetchOptions: { cache: 'no-store' } }, token),
  detail: (token: string, id: string, signal: AbortSignal) =>
    request<BookingDetail>({ url: '/admin/booking/' + id, signal, adapter: 'fetch', fetchOptions: { cache: 'no-store' } }, token),
  refund: (token: string, id: string, data: RefundRequest, key: string) =>
    request<Receipt>({
      url: '/admin/booking/' + id + '/refund', method: 'POST', data,
      headers: { 'Idempotency-Key': key },
    }, token),
}
