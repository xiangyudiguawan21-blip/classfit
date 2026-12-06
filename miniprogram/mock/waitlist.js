const env = require('../config/env')
const { schedules, paginate, courses } = require('./catalog')
const { preview, insertBooking } = require('./booking')
const { timestamp, shanghaiTime } = require('../services/transaction-time')

const records = []
const confirmed = new Map()
const active = (row) => row.status === 0 || (row.status === 1 && !row.convertedBookingId)
let serial = 0

function advanceWaitlist(schedule, now = Date.now()) {
  if (schedule.demoReleaseAt && now >= schedule.demoReleaseAt) {
    schedule.demoReleaseAt = null
    schedule.bookedCount -= 1
  }
  let notified = false
  for (const row of records.filter((item) => item.scheduleId === schedule.id && active(item))) {
    if (row.status === 1 && now > timestamp(row.expireAt)) {
      row.status = 3
      schedule.bookedCount -= 1
    }
    if (row.status !== 0) continue
    const start = timestamp(schedule.startTime)
    if (now >= start) row.status = 3
    else if (schedule.bookedCount + (schedule.groupLocked || 0) < schedule.capacity) {
      row.status = 1
      row.expireAt = shanghaiTime(Math.min(now + 600000, start))
      schedule.bookedCount += 1
      notified = true
      require('./notifications').notify(row.userId, 2, '候补名额已锁定', row.courseName + ' · 请于 ' + row.expireAt + ' 前确认', 'waitlist', row.id)
    }
  }
  schedule.waitlistCount = records.filter((row) => row.scheduleId === schedule.id && row.status === 0).length
  return notified
}

function view(row) {
  const { userId, ...publicFields } = row
  const queue = records.filter((entry) => entry.scheduleId === row.scheduleId && entry.status === 0)
  return { ...publicFields, position: row.status === 0 ? queue.indexOf(row) + 1 : null, waitlistCount: queue.length }
}

function seedVisualWaitlist(owner, now) {
  const userId = '1847362910283746305'
  if (env.MOCK_TRANSACTION_SCENARIO !== 'visual' || owner.userId !== userId ||
      schedules.some((row) => row.id === '1847362910283746781')) return

  const courseId = '1847362910283746681'
  const courseName = '基础瑜伽'
  const base = schedules[0]
  courses.push({ id: courseId, name: courseName, type: 1, difficulty: 1, durationMinutes: 60,
    coverUrl: '/assets/account/yoga-waitlist-hero.png', coachName: base.coachName, status: 1 })

  const fixtures = [
    { suffix: 1, status: 0, startOffset: 3600000, bookedCount: 1 },
    { suffix: 2, status: 1, startOffset: 5400000, bookedCount: 1, expireAt: shanghaiTime(now + 600000) },
    { suffix: 3, status: 3, startOffset: -7200000, bookedCount: 0, expireAt: shanghaiTime(now - 7200000) },
  ]
  for (const { suffix, status, startOffset, bookedCount, expireAt = null } of fixtures) {
    const row = { ...base, id: '184736291028374678' + suffix, courseId, courseName, courseType: 1,
      startTime: shanghaiTime(now + startOffset), endTime: shanghaiTime(now + startOffset + 3600000),
      price: 0, capacity: 1, bookedCount, waitlistCount: 0 }
    schedules.push(row)
    const { id: scheduleId, coachName, venueName, startTime } = row
    const record = { id: '184736291028649000' + suffix, userId, scheduleId, courseName, coachName, venueName, startTime,
      status, expireAt, createTime: shanghaiTime(now - (suffix === 3 ? 10800000 : 30000 * suffix)) }
    // An existing queue entry gives the screenshot member a real second position.
    if (suffix === 1) records.push({ ...record, id: '1847362910286490004', userId: '1847362910283746306' })
    records.push(record)
  }
}

function waitlistResponse({ path, method, query, data, owner, header, now, response, ok }) {
  if (!/^\/waitlist(?:\/|$)/.test(path)) return
  if (owner.role !== 0) return response(1002, '仅会员可候补')
  seedVisualWaitlist(owner, now)
  schedules.forEach((row) => advanceWaitlist(row, now))
  const mine = records.filter((row) => row.userId === owner.userId)
  if (path === '/waitlist/my' && method === 'GET') {
    return ok(paginate(mine.slice().reverse().filter((row) => !query.status ||
      query.status.split(',').includes(String(row.status))).map(view), query))
  }
  const position = /^\/waitlist\/position\/(\d+)$/.exec(path)
  if ((position && method === 'GET') || (path === '/waitlist' && method === 'POST')) {
    const schedule = schedules.find((row) => row.id === (position ? position[1] : data.scheduleId))
    if (!schedule) return response(1209, '场次不存在')
    const current = mine.slice().reverse().find((row) => row.scheduleId === schedule.id && active(row))
    if (position) {
      const row = current || mine.slice().reverse().find((item) => item.scheduleId === schedule.id)
      return row ? ok({ ...view(row), waitlistId: row.id, remain: schedule.capacity - schedule.bookedCount - (schedule.groupLocked || 0),
        serverTime: shanghaiTime(now), updatedAt: shanghaiTime(now) }) : response(1302, '您尚未加入该场次候补')
    }
    if (current) return response(1301, '您已在该场次候补队列中')
    if (schedule.bookedCount + (schedule.groupLocked || 0) < schedule.capacity || now >= timestamp(schedule.startTime) || now < timestamp(schedule.saleTime)) {
      return response(1207, '当前场次不接受候补，请刷新')
    }
    const { id: scheduleId, courseName, coachName, venueName, startTime } = schedule
    const row = { id: '1847362910286' + String(++serial).padStart(6, '0'), scheduleId, userId: owner.userId,
      courseName, coachName, venueName, startTime, status: 0, expireAt: null, createTime: shanghaiTime(now) }
    if (schedule.id === '1847362910283746706' && !schedule.demoReleaseScheduled) {
      schedule.demoReleaseScheduled = true
      schedule.demoReleaseAt = now + 45000
    }
    records.push(row)
    schedule.waitlistCount += 1
    return ok({ ...view(row), waitlistId: row.id })
  }
  const match = /^\/waitlist\/(\d+)(\/confirm)?$/.exec(path)
  if (!match) return
  const row = records.find((item) => item.id === match[1])
  if (!row) return response(1302, '候补记录不存在')
  if (row.userId !== owner.userId) return response(1002, '非本人候补')
  const schedule = schedules.find((item) => item.id === row.scheduleId)
  if (!match[2] && method === 'DELETE') {
    if (row.convertedBookingId) return response(1405, '已生成正式预约，请前往我的预约取消')
    if (!active(row)) return response(1302, '候补已失效')
    if (row.status === 1) schedule.bookedCount -= 1
    row.status = 2
    const nextWaitlistNotified = advanceWaitlist(schedule, now)
    return ok({ waitlistId: row.id, status: 2, cancelTime: shanghaiTime(now), nextWaitlistNotified })
  }
  if (match[2] && method === 'POST') {
    const key = header['Idempotency-Key']
    if (!key) return response(1003, '缺少幂等键')
    const operation = row.id + ':' + key
    if (confirmed.has(operation)) return ok(confirmed.get(operation))
    if (row.convertedBookingId) return response(1203, '该候补已确认')
    if (row.status === 3 || now >= timestamp(schedule.startTime)) return response(1303, '递补确认已超时')
    if (row.status !== 1) return response(1302, '候补未递补或已失效')
    const quote = preview(owner, schedule, data, now, true)
    if (!quote.canBook) return response(quote.failCode, quote.failMsg)
    schedule.bookedCount -= 1
    const booking = insertBooking(owner, schedule, quote, now)
    row.convertedBookingId = booking.id
    const result = { waitlistId: row.id, waitlistStatus: row.status, bookingId: booking.id, orderNo: booking.orderNo,
      bookingStatus: booking.status, payAmount: booking.payAmount, needPay: booking.status === 0,
      paymentOrderNo: booking.payment && booking.payment.orderNo, remain: schedule.capacity - schedule.bookedCount - (schedule.groupLocked || 0),
      expireAt: row.expireAt, convertedAt: shanghaiTime(now) }
    confirmed.set(operation, result)
    return ok(result)
  }
}

module.exports = { waitlistResponse, advanceWaitlist }
