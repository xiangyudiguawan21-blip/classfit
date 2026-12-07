const env = require('../config/env')
const { schedules, paginate } = require('./catalog')
const { bookings, decodeQuery, expireUnpaid, insertBooking } = require('./booking')
const { timestamp, shanghaiTime } = require('../services/transaction-time')

const hour = 3600000

function listing(booking, now) {
  const { id, orderNo, status, payAmount, checkinCode, createTime, schedule } = booking
  return {
    id, orderNo, status, payAmount, createTime, scheduleId: schedule.id,
    courseName: schedule.courseName, courseType: schedule.courseType, coachName: schedule.coachName,
    venueName: schedule.venueName, startTime: schedule.startTime, endTime: schedule.endTime,
    checkinCode: status === 1 ? checkinCode : null,
    canCancel: [0, 1].includes(status) && now < timestamp(schedule.startTime), canReview: status === 3 && !require('./reviews').hasReview(id),
  }
}

function reservationsResponse({ url, method, data, owner, response }) {
  const [path, search = ''] = url.split('?')
  const match = /^\/booking\/(\d+)(?:\/(qrcode|cancel))?$/.exec(path)
  const now = Date.now()
  expireUnpaid(now)
  const ok = (result) => response(0, 'ok', result)

  if (path === '/booking/my' && method === 'GET') {
    const query = decodeQuery(search)
    const records = bookings.filter((booking) => booking.userId === owner.userId).map((booking) => listing(booking, now))
      .filter((row) => (!query.status || query.status.split(',').includes(String(row.status))) &&
        (query.type !== 'upcoming' || (timestamp(row.startTime) >= now && [0, 1].includes(row.status))) &&
        (query.type !== 'history' || timestamp(row.endTime) < now) &&
        (!query.startDate || row.startTime.slice(0, 10) >= query.startDate) &&
        (!query.endDate || row.startTime.slice(0, 10) <= query.endDate))
      .sort((a, b) => b.startTime.localeCompare(a.startTime) || b.id.localeCompare(a.id))
    return ok(paginate(records, query))
  }
  if (!match) return
  const booking = bookings.find((item) => item.id === match[1])
  if (!booking) return response(1003, '预约记录不存在')
  if (booking.userId !== owner.userId) return response(1002, '无权操作该预约')
  const row = listing(booking, now)
  if (!match[2] && method === 'GET') {
    return ok({ ...booking, ...row })
  }
  if (match[2] === 'qrcode' && method === 'GET') {
    const expire = timestamp(row.startTime) + 30 * 60000
    if (row.status !== 1 || now > expire) return response(1405, '当前预约状态不可展示核销码')
    return ok({
      bookingId: row.id, checkinCode: row.checkinCode, status: row.status, courseName: row.courseName,
      startTime: row.startTime, expireTime: shanghaiTime(expire),
      qrContent: 'classfit://checkin?code=' + row.checkinCode + '&bookingId=' + row.id,
    })
  }
  if (match[2] !== 'cancel' || method !== 'POST') return
  if (!row.canCancel) return response(1405, '当前状态不可取消')
  const before = (timestamp(row.startTime) - now) / hour
  const rule = booking.cancelRuleSnapshot.find((entry) => before >= entry.hoursBefore)
  const ratio = booking.status === 0 || booking.liabilityType ? 0 : rule.feeRatio
  const paid = booking.status === 0 ? 0 : booking.payAmount
  const cancelPenalty = Math.min(paid, Math.round(booking.totalAmount * ratio * 100) / 100)
  const refundAmount = Math.round((paid - cancelPenalty) * 100) / 100
  const refundCredits = ratio === 0 ? booking.deductCredits : 0
  if (ratio && (cancelPenalty || booking.deductCredits) && !data.confirmPenalty) {
    return response(1003, cancelPenalty ? '取消将扣除 ' + cancelPenalty.toFixed(2) + ' 元，请确认后重试' : '取消后将保留已扣的次卡次数，请确认后重试')
  }
  if (booking.status === 0) booking.payment.status = 2
  booking.status = refundAmount > 0 ? 5 : 2
  booking.cancelPenalty = cancelPenalty
  booking.cancelTime = shanghaiTime(now)
  const refundNo = refundAmount > 0 ? 'R' + booking.orderNo.slice(1) : null
  booking.refund = refundNo ? { refundNo, refundAmount, refundStatus: 0 } : null
  booking.schedule.bookedCount -= 1
  const couponReturned = require('./assets').returnAssets(booking, refundCredits, now)
  const waitlistNotified = require('./waitlist').advanceWaitlist(booking.schedule, now)
  require('./notifications').notify(owner.userId, 3, '预约已取消', row.courseName, 'booking', row.id)
  if (refundNo) require('./notifications').notify(owner.userId, 6, '退款处理中',
    row.courseName + ' · ¥' + refundAmount.toFixed(2), 'booking', row.id)
  return ok({
    bookingId: booking.id, status: booking.status, liabilityType: booking.liabilityType, cancelTime: booking.cancelTime,
    cancelPenalty, refundAmount, refundCredits, couponReturned, pointsDeducted: 0, refundNo,
    refundStatus: refundNo ? 0 : null, ruleName: ratio ? '开课前阶梯扣费（' + ratio * 100 + '%）' : '免费取消',
    waitlistNotified,
  })
}

const demoMember = '1847362910283746305'
let seeded = false

function seedReservationVisuals(context) {
  const { owner, now } = context
  if (seeded || env.MOCK_RESERVATIONS_SCENARIO !== 'demo' || owner.userId !== demoMember) return
  seeded = true

  const boxing = schedules.find((row) => row.id.endsWith('6701'))
  const repair = env.MOCK_TRANSACTION_SCENARIO === 'member-repair'
  const yoga = { ...boxing, id: '1847362910283746771',
    courseName: repair ? '进阶瑜伽核心稳定与全身柔韧恢复综合训练课' : '基础瑜伽', courseType: 1,
    venueName: repair ? 'ClassFit 城西运动恢复与体能训练综合体验中心' : boxing.venueName,
    startTime: shanghaiTime(now + 5400000), endTime: shanghaiTime(now + 9000000), bookedCount: 0, price: 39 }
  const paid = { ...boxing, id: '1847362910283746770', startTime: shanghaiTime(now + 7200000),
    endTime: shanghaiTime(now + 10800000), bookedCount: 0 }
  const quote = (row) => ({ needPay: true, deductCredits: 0, payAmount: row.price, couponDiscount: 0 })
  const confirmed = insertBooking(owner, paid, quote(paid), now, true)
  confirmed.payment.status = 1
  confirmed.payment.payTime = shanghaiTime(now)
  confirmed.status = 1
  insertBooking(owner, yoga, quote(yoga), now, true)

  const past = { ...boxing, id: '1847362910283746772', startTime: shanghaiTime(now - 7200000),
    endTime: shanghaiTime(now - 3600000), bookedCount: 0 }
  const refunding = insertBooking(owner, past, quote(past), now - 86400000, true)
  refunding.status = 5
  refunding.payment.status = 1
  refunding.cancelTime = shanghaiTime(now - 10800000)
  refunding.cancelPenalty = 14.7
  refunding.refund = { refundStatus: 0, refundAmount: 34.3, refundNo: 'R' + refunding.orderNo.slice(1) }

  const checked = insertBooking(owner, { ...past, id: '1847362910283746773' }, quote(past), now - 86400000, true)
  checked.status = 3
  checked.payment.status = 1
  checked.checkinType = 2
  checked.checkinReason = '现场设备恢复后补录'
  checked.checkinBy = boxing.coachId
  checked.checkinTime = past.endTime

  const full = schedules.find((row) => row.id.endsWith('6706'))
  require('./waitlist').waitlistResponse({ ...context, path: '/waitlist', method: 'POST', data: { scheduleId: full.id } })
  // In this preset keep the demo entry queued for screenshots.
  full.demoReleaseAt = null
  require('./groups').groupsResponse({ ...context, path: '/group-buy', method: 'POST', data: { scheduleId: boxing.id, minMembers: 2 },
    header: { 'Idempotency-Key': '71e5ae72-3e25-4a2c-aa96-eff417644443' } })
}

module.exports = { reservationsResponse, seedReservationVisuals }
