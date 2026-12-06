const env = require('../config/env')
const { schedules, scheduleView } = require('./catalog')
const { timestamp, shanghaiTime } = require('../services/transaction-time')

const bookings = []
const payments = new Map()
const submitted = new Map()
let serial = 0
const cancelRules = [
  { hoursBefore: 24, feeRatio: 0, deductCredits: 0 },
  { hoursBefore: 12, feeRatio: 0.30, deductCredits: 0 },
  { hoursBefore: 0, feeRatio: 0.50, deductCredits: 0 },
]

function insertBooking(owner, row, quote, now, fixture = false) {
  const sequence = String(++serial).padStart(6, '0')
  const orderTail = shanghaiTime(now).replace(/\D/g, '') + sequence
  const paymentWindow = env.MOCK_TRANSACTION_SCENARIO === 'payment-expiry' ? 30000 : 900000
  const booking = {
    id: '1847362910284' + sequence,
    userId: owner.userId,
    nickname: owner.nickname,
    schedule: row,
    orderNo: 'B' + orderTail,
    status: quote.needPay ? 0 : 1,
    totalAmount: quote.totalAmount ?? row.price,
    discountAmount: quote.couponDiscount,
    payAmount: quote.payAmount,
    cardId: quote.cardId,
    userCouponId: quote.userCouponId,
    deductCredits: quote.deductCredits,
    checkinCode: 'CF' + sequence,
    checkinType: null,
    checkinReason: '',
    checkinBy: null,
    checkinTime: null,
    liabilityType: 0,
    cancelRuleSnapshot: cancelRules,
    cancelPenalty: 0,
    refund: null,
    createTime: shanghaiTime(now),
    expireTime: quote.needPay ? shanghaiTime(Math.min(now + paymentWindow, timestamp(row.startTime))) : null,
    payment: quote.needPay ? { orderNo: 'P' + orderTail, status: 0, channel: 1, payTime: null } : null,
  }
  row.bookedCount += 1
  bookings.push(booking)
  if (!fixture) require('./assets').useAssets(booking, now)
  if (booking.payment) payments.set(booking.payment.orderNo, booking)
  else if (!fixture) notifyBooked(booking)
  return booking
}

function notifyBooked(booking) {
  require('./notifications').notify(booking.userId, 5, '预约成功', booking.schedule.courseName, 'booking', booking.id)
}

function expireUnpaid(now) {
  for (const booking of bookings) {
    if (booking.status === 0 && now >= timestamp(booking.expireTime)) {
      booking.status = 2
      booking.payment.status = 2
      booking.schedule.bookedCount -= 1
      require('./assets').returnAssets(booking, 0, now)
      require('./waitlist').advanceWaitlist(booking.schedule, now)
    }
  }
}

function preview(owner, row, data, now, reserved = false) {
  const { cardId, userCouponId } = data
  const { status, remain, price } = scheduleView(row, now)
  const { bookingCard, bookingCoupon } = require('./assets')
  const card = cardId && bookingCard(owner, row, cardId, now)
  const coupon = userCouponId && bookingCoupon(owner, userCouponId, price, cardId, now)
  const failCode = status === 0 ? 1206 : now >= timestamp(row.startTime) ? 1207 :
    (status === 2 && !reserved) ? 1201 :
      bookings.some((booking) => booking.userId === owner.userId && booking.schedule === row && [0, 1].includes(booking.status)) ? 1203 :
        cardId && !card ? 1204 : userCouponId && (!coupon || coupon.code) ? 1401 : null
  const failMsg = {
    1206: '该场次尚未开售', 1201: '该场次已约满', 1207: '当前场次不可约',
    1203: '您已有该场次的预约', 1204: '会员卡次数不足或不适用', 1401: (coupon && coupon.reason) || '优惠券不适用',
  }[failCode] || null
  const couponDiscount = !failCode && coupon ? coupon.discountAmount : 0
  const payAmount = card && !failCode ? 0 : Math.round((price - couponDiscount) * 100) / 100
  return {
    scheduleId: row.id, cardId: cardId || null, userCouponId: userCouponId || null,
    totalAmount: price, cardDeduct: card && !failCode ? price : 0, deductCredits: card && card.totalCredits && !failCode ? 1 : 0,
    couponDiscount, payAmount, remain, canBook: !failCode, needPay: payAmount > 0, failCode, failMsg,
    priceDetail: [{ name: '场次原价', amount: price }, ...(couponDiscount ? [{ name: coupon.name, amount: -couponDiscount }] : [])],
  }
}

function decodeQuery(search) {
  return Object.fromEntries(search.split('&').filter(Boolean).map((pair) => pair.split('=').map(decodeURIComponent)))
}

function bookingResponse({ url, method, data, header, owner, response }) {
  const [path] = url.split('?')
  const ok = (result) => response(0, 'ok', result)
  const now = Date.now()
  expireUnpaid(now)
  if (method === 'POST' && ['/booking', '/booking/preview'].includes(path)) {
    const row = schedules.find((item) => item.id === data.scheduleId)
    if (!row) return response(1209, '场次不存在')
    require('./waitlist').advanceWaitlist(row, now)
    if (path === '/booking/preview') return ok(preview(owner, row, data, now))
    const key = header['Idempotency-Key']
    if (!key || data.source !== 'miniapp') return response(1003, '约课参数无效')
    const idempotency = owner.userId + ':' + key
    if (submitted.has(idempotency)) return ok(submitted.get(idempotency))
    const quote = preview(owner, row, data, now)
    if (!quote.canBook) return response(quote.failCode, quote.failMsg)
    const booking = insertBooking(owner, row, quote, now)
    const result = {
      bookingId: booking.id, orderNo: booking.orderNo, status: booking.status, payAmount: booking.payAmount,
      totalAmount: booking.totalAmount, discountAmount: quote.couponDiscount, couponDiscount: quote.couponDiscount,
      deductCredits: booking.deductCredits, needPay: booking.status === 0, paymentOrderNo: booking.payment && booking.payment.orderNo,
      expireTime: booking.expireTime, remain: scheduleView(row, now).remain, scheduleId: row.id,
    }
    submitted.set(idempotency, result)
    return ok(result)
  }
}

module.exports = { bookingResponse, bookings, payments, insertBooking, decodeQuery, expireUnpaid, preview, notifyBooked }
