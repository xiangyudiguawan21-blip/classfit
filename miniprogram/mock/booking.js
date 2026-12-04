const { schedules, scheduleView, paginate } = require('./catalog')
const { timestamp, shanghaiTime } = require('../services/transaction-time')

const bookings = []
const payments = new Map()
const submitted = new Map()
const cardId = '1847362910283747101'
const demoMember = '1847362910283746305'
let credits = 10
let serial = 0
const hour = 3600000
const cancelRules = [
  { hoursBefore: 24, feeRatio: 0, deductCredits: 0 },
  { hoursBefore: 12, feeRatio: 0.30, deductCredits: 0 },
  { hoursBefore: 0, feeRatio: 0.50, deductCredits: 0 },
]

function insertBooking(owner, row, useCard, now) {
  const sequence = String(++serial).padStart(6, '0')
  const orderTail = shanghaiTime(now).replace(/\D/g, '') + sequence
  const booking = {
    id: '1847362910284' + sequence,
    userId: owner.userId,
    nickname: owner.nickname,
    schedule: row,
    orderNo: 'B' + orderTail,
    status: useCard ? 1 : 0,
    totalAmount: row.price,
    discountAmount: 0,
    payAmount: useCard ? 0 : row.price,
    cardId: useCard ? cardId : null,
    deductCredits: useCard ? 1 : 0,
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
    expireTime: useCard ? null : shanghaiTime(Math.min(now + 900000, timestamp(row.startTime))),
    payment: useCard ? null : { orderNo: 'P' + orderTail, status: 0, channel: 1, payTime: null },
  }
  row.bookedCount += 1
  bookings.push(booking)
  if (booking.payment) payments.set(booking.payment.orderNo, booking)
  return booking
}

function expireUnpaid(now) {
  for (const booking of bookings) {
    if (booking.status === 0 && now > timestamp(booking.expireTime)) {
      booking.status = 2
      booking.payment.status = 2
      booking.schedule.bookedCount -= 1
      require('./waitlist').advanceWaitlist(booking.schedule, now)
    }
  }
}

function preview(owner, row, card, now) {
  const { status, remain, price } = scheduleView(row, now)
  const failCode = status === 0 ? 1206 : status === 2 ? 1201 :
    status === 3 || now >= timestamp(row.startTime) ? 1207 :
      bookings.some((booking) => booking.userId === owner.userId && booking.schedule === row && [0, 1].includes(booking.status)) ? 1203 :
        card && (owner.userId !== demoMember || card !== cardId || credits < 1 || row.courseType !== 2) ? 1204 : null
  const failMsg = {
    1206: '该场次尚未开售', 1201: '该场次已约满', 1207: '当前场次不可约',
    1203: '您已有该场次的预约', 1204: '会员卡次数不足或不适用',
  }[failCode] || null
  return {
    scheduleId: row.id, totalAmount: price, cardDeduct: card && !failCode ? price : 0,
    couponDiscount: 0, payAmount: card && !failCode ? 0 : price, remain, canBook: !failCode,
    needPay: !card, failCode, failMsg, priceDetail: [{ name: '场次原价', amount: price }],
  }
}

function decodeQuery(search) {
  return Object.fromEntries(search.split('&').filter(Boolean).map((pair) => pair.split('=').map(decodeURIComponent)))
}

function bookingResponse({ url, method, data, header, owner, response }) {
  const [path, search = ''] = url.split('?')
  const query = decodeQuery(search)
  const ok = (result) => response(0, 'ok', result)
  const now = Date.now()
  expireUnpaid(now)

  if (method === 'GET' && path === '/card/list') {
    const records = owner.userId === demoMember && credits > 0 ? [{
      id: cardId, name: '10 次搏击卡', status: 1, type: 1, totalCredits: 10, remainCredits: credits,
    }] : []
    return ok(paginate(records, query))
  }

  if (method === 'POST' && ['/booking', '/booking/preview'].includes(path)) {
    const row = schedules.find((item) => item.id === data.scheduleId)
    if (!row) return response(1209, '场次不存在')
    if (path === '/booking/preview') return ok(preview(owner, row, data.cardId, now))
    const key = header['Idempotency-Key']
    if (!key || data.source !== 'miniapp') return response(1003, '约课参数无效')
    const idempotency = owner.userId + ':' + key
    if (submitted.has(idempotency)) return ok(submitted.get(idempotency))
    const quote = preview(owner, row, data.cardId, now)
    if (!quote.canBook) return response(quote.failCode, quote.failMsg)
    if (data.cardId) credits -= 1
    const booking = insertBooking(owner, row, Boolean(data.cardId), now)
    const result = {
      bookingId: booking.id, orderNo: booking.orderNo, status: booking.status, payAmount: booking.payAmount,
      totalAmount: booking.totalAmount, discountAmount: 0, couponDiscount: 0, deductCredits: booking.deductCredits,
      needPay: booking.status === 0, paymentOrderNo: booking.payment && booking.payment.orderNo,
      expireTime: booking.expireTime, remain: row.capacity - row.bookedCount, scheduleId: row.id,
    }
    submitted.set(idempotency, result)
    return ok(result)
  }
}

function refundCredit(count) { credits += count }

module.exports = { bookingResponse, bookings, payments, insertBooking, decodeQuery, expireUnpaid, refundCredit }
