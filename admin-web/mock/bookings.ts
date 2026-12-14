import type { BookingDetail, Receipt } from '../src/api/bookings'
import { refundLimit } from '../src/refund-limit'
import { todayInShanghai } from '../src/date'

function sample(index: number): BookingDetail {
  const date = todayInShanghai()
  const status = [1, 1, 0, 2, 3, 4, 5, 6][index % 8]
  const paid = status !== 0 && status !== 2
  const time = date + ' 09:00:00'
  const suffix = String(index).padStart(2, '0')
  return {
    id: '18473629102837468' + suffix, orderNo: 'B-MOCK-' + suffix, status, createTime: time,
    user: { id: '18473629102837463' + suffix, nickname: '演示会员' + suffix, phone: '188000000' + suffix, creditScore: 100 },
    schedule: { id: '18473629102837467' + suffix, courseName: index % 2 ? '体能基础' : '燃脂搏击',
      venueName: '滨江旗舰店', coachName: '李教练', startTime: date + ' 19:00:00', endTime: date + ' 20:00:00' },
    totalAmount: 49, discountAmount: 0, payAmount: 49, cardId: null, userCouponId: null,
    checkinCode: null, checkinTime: status === 3 ? time : null, checkinType: status === 3 ? 1 : null,
    checkinReason: null, checkinBy: null, cancelTime: status === 2 ? time : null, cancelPenalty: 0,
    liabilityType: 0, cancelRuleSnapshot: [{ hoursBefore: 24, feeRatio: 0, deductCredits: 0 }],
    payment: paid ? { orderNo: 'P-MOCK-' + suffix, amount: 49, status: status === 6 ? 3 : 1,
      channel: 1, payTime: time, refundAmount: status === 6 ? 49 : 0 } : null,
    refund: status >= 5 ? { refundNo: 'R-MOCK-' + suffix, amount: 49, status: status - 5,
      reason: '演示退款', applyTime: time, refundTime: status === 6 ? time : null } : null,
  }
}

export function mockBookings() {
  const orders = Array.from({ length: 16 }, (_, index) => sample(index))
  const receipts = new Map<string, Receipt>()

  function page(query: URLSearchParams) {
    const keyword = query.get('keyword') || ''
    const size = Number(query.get('pageSize') || 10)
    const start = (Number(query.get('page') || 1) - 1) * size
    const matches = orders.filter(({ orderNo, user, status, schedule }) => {
      const date = schedule.startTime.slice(0, 10)
      return [orderNo, user.nickname, user.phone].some(field => field.includes(keyword))
        && (!query.has('status') || query.get('status') === String(status))
        && (!query.has('scheduleId') || query.get('scheduleId') === schedule.id)
        && date >= (query.get('startDate') || '') && date <= (query.get('endDate') || '9999')
    })
    const records = matches.slice(start, start + size).map(({ id, orderNo, user, schedule, status, payAmount, createTime, refund }) => ({
      ...schedule, scheduleId: schedule.id, id, orderNo, status, payAmount, createTime, refundStatus: refund?.status,
      nickname: user.nickname, phone: user.phone.slice(0, 3) + '****' + user.phone.slice(-4),
    }))
    return { records, total: matches.length, pages: Math.ceil(matches.length / size) }
  }

  function refund(order: BookingDetail, key: string, body: Record<string, unknown>) {
    const previous = receipts.get(order.id + key)
    if (previous) return { code: 0, msg: 'ok', data: previous }
    if (order.refund) return { code: 1203, msg: '已申请退款', data: null }
    const limit = refundLimit(order)
    if (limit == null) return { code: 1405, msg: '当前状态不可退款', data: null }
    const amount = Number(body.amount)
    if (!key || !String(body.reason || '').trim() || !(amount > 0 && Math.round(amount * 100) <= limit)) {
      return { code: 1003, msg: '请核对退款参数', data: null }
    }
    const refundNo = 'R-' + order.orderNo
    const receipt = { refundNo, refundAmount: amount, refundCredits: 0, couponReturned: false, status: 0, bookingStatus: 5 }
    receipts.set(order.id + key, receipt)
    order.status = 5
    order.refund = { refundNo, amount, reason: String(body.reason), status: 0, applyTime: todayInShanghai(), refundTime: null }
    setTimeout(() => {
      order.status = 6
      if (order.refund) {
        order.refund.status = 1
        order.refund.refundTime = todayInShanghai()
      }
      if (order.payment) {
        order.payment.status = 3
        order.payment.refundAmount = amount
      }
    }, 2000)
    return { code: 0, msg: 'ok', data: receipt }
  }
  return { page, refund, find: (id: string) => orders.find(item => item.id === id) }
}
