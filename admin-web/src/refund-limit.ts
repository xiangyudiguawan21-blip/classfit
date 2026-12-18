import type { BookingDetail } from './api/bookings'

// 和服务端一样，同时受预约扣费和原支付单余额限制。金额比较统一使用分。
export function refundLimit(order: BookingDetail) {
  const payment = order.payment
  if (![1, 2, 3, 4].includes(order.status) || order.refund) return null
  if (!payment && order.payAmount !== 0) return null
  if (payment && (payment.status !== 1 || payment.channel !== 1)) return null
  const cents = (n: number) => Math.round(n * 100)
  const balance = payment ? cents(payment.amount) - cents(payment.refundAmount) : 0
  const limit = Math.min(cents(order.payAmount) - cents(order.cancelPenalty), balance)
  if (!Number.isSafeInteger(limit)) return null
  if (limit <= 0) return order.cardId || order.userCouponId ? 0 : null
  return limit
}
