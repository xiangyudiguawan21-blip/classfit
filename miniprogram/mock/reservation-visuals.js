const env = require('../config/env')
const { schedules } = require('./catalog')
const { insertBooking } = require('./booking')
const { waitlistResponse } = require('./waitlist')
const { groupsResponse } = require('./groups')
const { shanghaiTime } = require('../services/transaction-time')

const demoMember = '1847362910283746305'
let seeded = false

function seedReservationVisuals(context) {
  const { owner, now } = context
  if (seeded || env.MOCK_RESERVATIONS_SCENARIO !== 'demo' || owner.userId !== demoMember) return
  seeded = true

  const boxing = schedules.find((row) => row.id.endsWith('6701'))
  const yoga = { ...boxing, id: '1847362910283746771', courseName: '基础瑜伽', courseType: 1,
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
  waitlistResponse({ ...context, path: '/waitlist', method: 'POST', data: { scheduleId: full.id } })
  // In this preset keep the demo entry queued for screenshots.
  full.demoReleaseAt = null
  groupsResponse({ ...context, path: '/group-buy', method: 'POST', data: { scheduleId: boxing.id, minMembers: 2 },
    header: { 'Idempotency-Key': '71e5ae72-3e25-4a2c-aa96-eff417644443' } })
}

module.exports = { seedReservationVisuals }
