const env = require('../config/env')
const { bookings, decodeQuery, insertBooking } = require('./booking')
const { schedules, scheduleView, paginate } = require('./catalog')
const { windows, checkinType } = require('../services/checkin-window')
const { shanghaiTime } = require('../services/transaction-time')

const mockCoachUser = '1847362910283746302'
const demo = { userId: '1847362910283746305', nickname: '演示会员' }
for (const suffix of ['6704', '6705']) {
  const schedule = schedules.find((row) => row.id.endsWith(suffix))
  insertBooking(demo, schedule, { needPay: false, payAmount: 0, couponDiscount: 0,
    cardId: '1847362910283747101', userCouponId: null, deductCredits: 1 }, Date.now() - 7 * 86400000, true)
}

if (env.MOCK_TRANSACTION_SCENARIO === 'coach-teaching') {
  const regular = schedules.find((row) => row.id.endsWith('6704'))
  insertBooking({ userId: '1847362910283746399', nickname: '核销演示学员' }, regular, {
    needPay: false, payAmount: regular.price, couponDiscount: 0,
    cardId: null, userCouponId: null, deductCredits: 0,
  }, Date.now() - 6 * 86400000, true)
}

function coachResponse({ url, method, data, owner, response }) {
  if (!url.startsWith('/coach/')) return
  if (owner.role !== 1 || owner.userId !== mockCoachUser) return response(1002, '仅在岗教练可访问')
  const ok = (result) => response(0, 'ok', result)
  const [path, search = ''] = url.split('?')
  const query = decodeQuery(search)
  const now = Date.now()
  if (method === 'GET' && path === '/coach/schedule/today') {
    const date = query.date || shanghaiTime(now).slice(0, 10)
    const rows = schedules.filter((row) => row.startTime.startsWith(date)).map((row) => {
      const { opens, regularEnd, makeupEnd } = windows(row.startTime)
      return {
        ...scheduleView(row, now), scheduleId: row.id,
        checkedInCount: bookings.filter((booking) => booking.schedule === row && booking.status === 3).length,
        checkinStartTime: shanghaiTime(opens), regularCheckinEndTime: shanghaiTime(regularEnd), makeupDeadline: shanghaiTime(makeupEnd),
      }
    }).sort((a, b) => a.startTime.localeCompare(b.startTime))
    return ok(paginate(rows, query))
  }

  const match = /^\/coach\/schedule\/(\d+)\/students$/.exec(path)
  if (method === 'GET' && match) {
    const schedule = schedules.find((row) => row.id === match[1])
    if (!schedule) return response(1209, '场次不存在')
    const statuses = query.status ? query.status.split(',') : ['1', '3']
    const records = bookings.filter((booking) => booking.schedule === schedule && statuses.includes(String(booking.status)))
      .map((booking) => ({
        bookingId: booking.id, userId: booking.userId, nickname: booking.nickname, phone: '138****0003',
        status: booking.status, checkinTime: booking.checkinTime, checkinCode: booking.checkinCode,
        isNewUser: false, bookingTime: booking.createTime,
      })).sort((a, b) => a.bookingTime.localeCompare(b.bookingTime))
    return ok(paginate(records, query))
  }

  if (method !== 'POST' || path !== '/coach/checkin') return
  const booking = bookings.find((item) => data.checkinCode ? item.checkinCode === data.checkinCode : item.id === data.bookingId)
  if (!booking || (data.scheduleId && data.scheduleId !== booking.schedule.id)) return response(1003, '核销凭证无效或不属于本场次')
  if (owner.userId === booking.userId) return response(1002, '禁止教练核销本人预约订单')
  if (booking.status === 3) return response(1203, '该预约已核销，请勿重复操作')
  if (booking.status !== 1) return response(1405, '当前预约状态不可核销')
  const type = checkinType(booking.schedule.startTime, now)
  if (!type || (data.checkinType && type !== data.checkinType)) return response(1207, '不在此类核销的有效时间窗口内')
  const reason = typeof data.reason === 'string' ? data.reason.trim() : ''
  if (type === 2 && (!reason || reason.length > 255)) return response(1003, '异常补核销必须填写 1–255 字符的原因')
  if (type === 1 && !data.checkinCode) return response(1003, '常规核销需要核销码')
  Object.assign(booking, { status: 3, checkinType: type, checkinReason: type === 2 ? reason : '',
    checkinBy: owner.userId, checkinTime: shanghaiTime(now) })
  const { id, schedule, ...row } = booking
  return ok({
    bookingId: id, scheduleId: schedule.id, userId: row.userId, nickname: row.nickname, status: row.status,
    checkinType: row.checkinType, checkinReason: row.checkinReason, checkinBy: row.checkinBy, checkinTime: row.checkinTime,
    pointsEarned: 10, courseName: schedule.courseName, startTime: schedule.startTime,
  })
}

module.exports = { coachResponse }
