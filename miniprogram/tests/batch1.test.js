const assert = require('node:assert/strict')
const { beforeEach, afterEach, test } = require('node:test')
const env = require('../config/env')
const { login } = require('../services/auth')
const { request } = require('../services/request')
const { clearSession, saveSession } = require('../services/session')
const { syncClock } = require('../services/clock')
const { timestamp, shanghaiTime } = require('../services/transaction-time')
const { checkinType, scannedCode } = require('../services/checkin-window')
const { cacheDeadline, quotedDeadline } = require('../services/booking-state')

const realNow = Date.now
const baseline = timestamp('2026-12-03 12:00:00')
const memberId = '1847362910283746305'
const coachId = '1847362910283746302'
const scheduleIds = ['6701', '6702', '6703', '6704', '6705'].map((suffix) => '184736291028374' + suffix)
const mockFiles = ['transport', 'catalog', 'booking', 'reservations', 'coach', 'payment-substitute', 'coach-courses', 'waitlist', 'notifications', 'assets', 'reviews', 'groups']
const uuid = /^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/i

let now, mounted, navigation, storage, dialogs, confirmations, canvas, scanned

beforeEach(() => {
  now = baseline
  Date.now = () => now
  for (const file of mockFiles) delete require.cache[require.resolve('../mock/' + file)]
  env.USE_MOCK = true
  env.BASE_URL = ''
  env.MOCK_TRANSACTION_SCENARIO = 'standard'
  mounted = []
  navigation = []
  storage = new Map()
  dialogs = []
  confirmations = []
  canvas = []
  scanned = ''
  global.wx = {
    getStorageSync: (key) => storage.get(key),
    setStorageSync: (key, value) => storage.set(key, value),
    removeStorageSync: (key) => storage.delete(key),
    switchTab: ({ url }) => navigation.push(url),
    redirectTo: ({ url }) => navigation.push(url),
    navigateTo: ({ url }) => navigation.push(url),
    showToast() {},
    showModal(options) {
      dialogs.push(options)
      options.success({ confirm: confirmations.shift() })
    },
    scanCode(options) {
      assert.deepEqual(options.scanType, ['qrCode'])
      options.success({ result: scanned })
      options.complete()
    },
    createCanvasContext(id) {
      assert.equal(id, 'checkin')
      return { setFillStyle() {}, fillRect(...rect) { canvas.push(rect) }, draw() {} }
    },
    request() { assert.fail('离线运行不得发出实际请求') },
  }
  clearSession()
})

afterEach(() => {
  for (const page of mounted) page.onHide?.()
  clearSession()
  Date.now = realNow
})

async function signIn(role = 0) {
  return login({ phone: role === 0 ? '13800000003' : '13800000002', password: 'ClassFit@123' })
}

async function mount(route, options = {}) {
  const id = require.resolve('../pages/' + route + '/index')
  delete require.cache[id]
  let definition
  global.Page = (page) => { definition = page }
  require(id)
  const page = { ...definition, data: structuredClone(definition.data),
    setData(data, callback) { Object.assign(this.data, data); if (callback) callback() },
  }
  mounted.push(page)
  page.onLoad?.(options)
  await page.onShow?.()
  return page
}

function tap(url) {
  return { currentTarget: { dataset: { url } } }
}

function liveStub(reply, serverClockOffset = 0) {
  env.USE_MOCK = false
  env.BASE_URL = 'https://classfit.test'
  saveSession({ userId: memberId, role: 0, token: 'test-token' }, 'password')
  const calls = []
  wx.request = (options) => {
    const path = options.url.slice(env.BASE_URL.length)
    if (path === '/common/time' && serverClockOffset !== null) {
      return respond(options, { timestamp: now + serverClockOffset })
    }
    calls.push({ ...options, path })
    reply({ ...options, path })
  }
  return calls
}

function respond(options, data, code = 0, msg = 'ok') {
  options.success({ statusCode: 200, data: { code, msg, data } })
}

test('第五轮场馆、课程和课表使用接口状态并保留缺图时的记录与入口', async () => {
  env.MOCK_TRANSACTION_SCENARIO = 'catalog-visual'
  await signIn()
  await syncClock()
  const venues = await mount('member/venues')
  const [venue, remote] = venues.data.records
  assert.ok(venue.photo)
  assert.equal(remote.photo, '')
  const missing = await mount('member/venue', { id: remote.id })
  assert.equal(missing.data.detail.hasInfo, false)
  assert.equal(missing.data.detail.badge, '营业中')
  assert.deepEqual(missing.data.sessions, [])
  const gallery = await mount('member/venue', { id: venue.id })
  assert.match(gallery.data.detail.address, /江南大道/)
  assert.ok(gallery.data.detail.businessHours && gallery.data.detail.phone && gallery.data.detail.photo)
  assert.ok(gallery.data.sessions.length)
  gallery.openPage(tap('/pages/member/schedule/index?venueId=' + venue.id))
  assert.equal(navigation.pop(), '/pages/member/schedule/index?venueId=' + venue.id)
  venues.changeKeyword({ detail: { value: '无匹配场馆' } })
  await venues.search()
  assert.deepEqual(venues.data.records, [])
  await venues.clearSearch()
  assert.equal(venues.data.records.length, 2)

  const courses = await mount('member/courses')
  const failedPhotoEvent = (row) => ({ currentTarget: { dataset: { id: row.id, source: row.photo } } })
  const boxing = courses.data.records.find((row) => row.name === '燃脂搏击')
  assert.ok(boxing.photo)
  courses.photoFailed(failedPhotoEvent(boxing))
  assert.equal(courses.data.records.find((row) => row.id === boxing.id).photo, '')
  const boxingDetail = await mount('member/course', { id: boxing.id })
  assert.ok(boxingDetail.data.detail.photo)
  assert.equal(boxingDetail.data.detail.recentReviews[0].rating, 5)
  boxingDetail.photoFailed(failedPhotoEvent(boxingDetail.data.detail))
  await boxingDetail.refresh()
  assert.equal(boxingDetail.data.detail.photo, '')
  await courses.chooseType({ currentTarget: { dataset: { type: 1 } } })
  assert.equal(courses.data.records.length, 1)
  const [long] = courses.data.records
  assert.ok(long.name.length > 15)
  assert.equal(long.photo, '')
  const detail = await mount('member/course', { id: long.id })
  assert.equal(detail.data.detail.photo, '')
  assert.equal(detail.data.detail.ratingLabel, '暂无评分')
  assert.deepEqual(detail.data.detail.nextSchedules, [])

  const schedule = await mount('member/schedule', { venueId: venue.id })
  assert.equal(schedule.data.dates.length, 7)
  const rows = ['6710', '6711', '6712', '6713'].map((id) =>
    schedule.data.records.find((row) => row.id === '184736291028374' + id))
  assert.deepEqual(rows.map((row) => row.statusLabel), ['可约', '已满', '未开售', '已结束'])
  assert.match(rows[0].stockLabel, /^余/)
  assert.equal(rows[1].photo, '')
  assert.match(rows[2].saleLabel, /开售/)
  assert.equal(rows[3].stockLabel, '')
  assert.ok(rows[3].remain > 0)
  await schedule.pickDate({ currentTarget: { dataset: { date: rows[0].dateLabel } } })
  assert.ok(schedule.data.records.length)
  assert.ok(schedule.data.records.every((row) => row.dateLabel === rows[0].dateLabel))
  schedule.openPage(tap('/pages/member/session/index?id=' + rows[0].id))
  assert.equal(navigation.pop(), '/pages/member/session/index?id=' + rows[0].id)
  const session = await mount('member/session', { id: rows[0].id })
  assert.equal(session.data.detail.id, rows[0].id)
})

test('场馆资料可展示，课表加载失败区别于无排课', async () => {
  env.MOCK_TRANSACTION_SCENARIO = 'venue-detail'
  await signIn()
  const venue = await mount('member/venue', { id: '1847362910283746503' })
  assert.equal(venue.data.detail.hasInfo, true)
  assert.equal(venue.data.detail.phone, undefined)
  assert.deepEqual(venue.data.sessions, [])
  assert.match(venue.data.scheduleError, /暂时无法获取课表/)
  const home = await mount('member/booking')
  assert.equal(home.data.scheduleLoading, false)
  assert.match(home.data.scheduleError, /暂时无法获取课表/)
  assert.deepEqual(home.data.sessions, [])
  env.MOCK_TRANSACTION_SCENARIO = 'standard'
  await home.refresh()
  assert.equal(home.data.scheduleError, '')
  assert.ok(home.data.sessions.length)
})

test('首页经场馆、课程和课表进入场次，开售归零允许预结算并由服务端裁决', async () => {
  await signIn()
  await syncClock()
  const home = await mount('member/booking')
  assert.equal(home.data.upcoming[0].id, scheduleIds[2])
  assert.equal(home.data.upcoming[0].remaining, '00:01:00')
  home.openPage(tap('/pages/member/venues/index'))
  assert.equal(navigation.pop(), '/pages/member/venues/index')
  const venues = await mount('member/venues')
  venues.changeKeyword({ detail: { value: '  滨江  ' } })
  await venues.search()
  assert.equal(venues.data.records.length, 1)
  const venue = await mount('member/venue', { id: venues.data.records[0].id })
  assert.equal(venue.data.detail.coaches[0].realName, 'Leo')
  const courses = await mount('member/courses')
  assert.equal(courses.data.records.length, 2)
  const course = await mount('member/course', { id: courses.data.records[0].id })
  assert.ok(course.data.detail.nextSchedules.length)
  assert.equal('price' in course.data.detail, false)
  const schedule = await mount('member/schedule', { venueId: venue.data.detail.id })
  assert.ok(schedule.data.records.some((row) => row.id === scheduleIds[2]))
  await schedule.chooseDate({ detail: { value: '2026-12-03' } })
  assert.ok(schedule.data.records.every((row) => row.startTime.startsWith('2026-12-03')))
  const session = await mount('member/session', { id: scheduleIds[2] })
  assert.equal(session.data.canContinue, false)
  const premature = await mount('member/checkout', { scheduleId: scheduleIds[2] })
  assert.equal(premature.data.preview.failCode, 1206)
  now += 60000
  home.tick()
  session.tick()
  assert.equal(home.data.upcoming[0].remaining, '')
  assert.equal(session.data.canContinue, true)
  session.book()
  assert.equal(navigation.pop(), '/pages/member/checkout/index?scheduleId=' + scheduleIds[2])
  await premature.refresh()
  assert.equal(premature.data.preview.canBook, true)
  await premature.submit()
  assert.ok(premature.data.result.needPay)
})

test('现金下单、模拟支付与二次确认取消，服务端返回 30% 扣费和退款中', async () => {
  await signIn()
  await syncClock()
  const checkout = await mount('member/checkout', { scheduleId: scheduleIds[0] })
  assert.equal(checkout.data.preview.payAmount, 49)
  await checkout.submit()
  const { bookingId, paymentOrderNo, expireTime } = checkout.data.result
  assert.equal(bookingId.length, 19)
  assert.equal(navigation.pop(), '/pages/member/payment/index?orderNo=' + paymentOrderNo)
  const payment = await mount('member/payment', { orderNo: paymentOrderNo })
  assert.equal(payment.data.deadline, expireTime)
  assert.equal(payment.data.remaining, '00:15:00')
  assert.equal(payment.data.order.amount, 49)
  assert.equal(payment.data.label, '待支付')
  await payment.pay()
  assert.equal(payment.data.order.bookingStatus, 1)
  assert.equal(payment.data.label, '已支付')
  const reservations = await mount('member/reservations')
  assert.ok(reservations.data.records.some((row) => row.id === bookingId && row.statusLabel === '已确认'))
  const detail = await mount('member/reservation', { id: bookingId })
  assert.deepEqual(detail.data.detail.cancelRuleSnapshot.map((rule) => rule.feeRatio), [0, 0.3, 0.5])
  assert.equal(detail.data.liability, '用户常规取消')
  assert.ok(detail.data.slotTime.includes('–'))
  assert.match(detail.data.detail.schedule.venueAddress, /江南大道/)
  assert.equal(detail.data.detail.schedule.coachName, 'Leo')
  confirmations.push(true, false)
  await detail.cancel()
  assert.equal(detail.data.detail.status, 1)
  confirmations.push(true, true)
  await detail.cancel()
  assert.match(dialogs.at(-1).content, /14\.70/)
  assert.equal(detail.data.cancelResult.status, 5)
  assert.equal(detail.data.cancelResult.cancelPenalty, 14.7)
  assert.equal(detail.data.cancelResult.refundAmount, 34.3)
  assert.equal(detail.data.label, '退款中')
  await reservations.chooseStatus({ detail: { value: '6' } })
  assert.deepEqual(reservations.data.records.map((row) => row.id), [bookingId])
})

test('次卡零应付直达已确认，收费档取消保留所扣次卡次数', async () => {
  await signIn()
  const checkout = await mount('member/checkout', { scheduleId: scheduleIds[0] })
  assert.match(checkout.data.choices[1], /剩余 10 次/)
  await checkout.choose({ detail: { value: '1' } })
  assert.equal(checkout.data.preview.payAmount, 0)
  await checkout.submit()
  assert.equal(checkout.data.result.status, 1)
  assert.equal(checkout.data.result.deductCredits, 1)
  assert.equal(checkout.data.result.paymentOrderNo, null)
  assert.equal(navigation.length, 0)
  const detail = await mount('member/reservation', { id: checkout.data.result.bookingId })
  assert.equal(detail.data.detail.cardId, '1847362910283747101')
  confirmations.push(true, true)
  await detail.cancel()
  assert.equal(detail.data.cancelResult.status, 2)
  assert.equal(detail.data.cancelResult.refundCredits, 0)
  const cards = await request({ path: '/card/list', query: { status: 1 } })
  assert.equal(cards.records[0].remainCredits, 9)
})

test('免费档退还原扣一次，12 小时内现金订单返回 50% 费用', async () => {
  await signIn()
  now -= 8 * 3600000
  const checkout = await mount('member/checkout', { scheduleId: scheduleIds[0] })
  await checkout.choose({ detail: { value: '1' } })
  await checkout.submit()
  const detail = await mount('member/reservation', { id: checkout.data.result.bookingId })
  confirmations.push(true)
  await detail.cancel()
  assert.equal(detail.data.cancelResult.status, 2)
  assert.equal(detail.data.cancelResult.cancelPenalty, 0)
  assert.equal(detail.data.cancelResult.refundCredits, 1)
  const cards = await request({ path: '/card/list', query: { status: 1 } })
  assert.equal(cards.records[0].remainCredits, 10)

  now = baseline + 7 * 3600000
  const cash = await mount('member/checkout', { scheduleId: scheduleIds[0] })
  await cash.submit()
  const payment = await mount('member/payment', { orderNo: cash.data.result.paymentOrderNo })
  await payment.pay()
  const paid = await mount('member/reservation', { id: cash.data.result.bookingId })
  confirmations.push(true, true)
  await paid.cancel()
  assert.equal(paid.data.cancelResult.status, 5)
  assert.equal(paid.data.cancelResult.cancelPenalty, 24.5)
  assert.equal(paid.data.cancelResult.refundAmount, 24.5)
})

test('预约二维码绘制与扫码常规核销，重复提交按 1203 刷新', async () => {
  await signIn()
  const reservations = await mount('member/reservations')
  const booking = reservations.data.records.find((row) => row.scheduleId === scheduleIds[3])
  const detail = await mount('member/reservation', { id: booking.id })
  await detail.showQr()
  assert.ok(canvas.length > 100)
  assert.equal(detail.data.qr.bookingId, booking.id)
  scanned = detail.data.qr.qrContent
  detail.onHide()
  await signIn(1)
  const workbench = await mount('coach/workbench')
  assert.ok(workbench.data.records.some((row) => row.scheduleId === booking.scheduleId && row.mode === 1))
  await workbench.chooseDate({ detail: { value: '2026-12-10' } })
  assert.deepEqual(workbench.data.records, [])
  await workbench.today()
  assert.ok(workbench.data.records.length)
  const students = await mount('coach/students', { id: booking.scheduleId })
  assert.equal(students.data.mode, 1)
  assert.ok(students.data.records.some((row) => row.bookingId === booking.id))
  students.enterCheckin()
  assert.equal(students.data.checking, true)
  assert.equal(students.data.remaining, '00:40:00')
  assert.equal(students.data.remainingDegrees, 240)
  students.setCode({ detail: { value: 'BAD' } })
  await students.submitCode()
  assert.match(students.data.actionError, /8 位核销码/)
  await students.scan()
  assert.equal(students.data.code, scannedCode(scanned))
  assert.equal(students.data.result, null)
  assert.equal(students.data.records[0].status, 1)
  await students.submitCode()
  assert.equal(students.data.checking, false)
  assert.equal(students.data.result.checkinType, 1)
  assert.equal(students.data.records[0].status, 3)
  assert.equal(students.data.pendingStudent, null)
  students.enterCheckin()
  assert.equal(students.data.checking, false)
  await students.chooseStatus({ detail: { value: '2' } })
  assert.equal(students.data.pendingStudent, null)
  await assert.rejects(request({ path: '/coach/checkin', method: 'POST',
    data: { scheduleId: booking.scheduleId, checkinCode: scannedCode(scanned), checkinType: 1 },
  }), { code: 1203 })

  const { insertBooking } = require('../mock/booking')
  const schedule = require('../mock/catalog').schedules.find((row) => row.id === booking.scheduleId)
  const second = insertBooking({ userId: '1847362910283746310', nickname: '演示学员' }, schedule,
    { needPay: false, payAmount: 0, couponDiscount: 0, deductCredits: 0 }, now, true)
  await students.refresh()
  assert.equal(students.data.pendingStudent.bookingId, second.id)
  students.enterCheckin()
  assert.equal(students.data.checking, true)
  students.setCode({ detail: { value: second.checkinCode } })
  await students.submitCode()
  assert.equal(students.data.checking, false)
  assert.equal(students.data.pendingStudent, null)
  now += 60 * 60000
  await students.submitCode()
  assert.match(students.data.actionError, /窗口已关闭/)
  await signIn()
  await detail.onShow()
  assert.equal(detail.data.checkinLabel, '常规核销')
  assert.equal(detail.data.detail.checkinBy, coachId)
})

test('补核销校验空白原因与服务端拒绝，成功回显原因、类型与教练 ID', async () => {
  await signIn(1)
  const students = await mount('coach/students', { id: scheduleIds[4] })
  assert.equal(students.data.mode, 2)
  const student = students.data.records[0]
  students.openMakeup({ currentTarget: { dataset: { id: student.bookingId } } })
  students.setReason({ detail: { value: '  \t  ' } })
  await students.submitMakeup()
  assert.equal(students.data.actionError, '请填写原因')
  students.setReason({ detail: { value: '补'.repeat(256) } })
  await students.submitMakeup()
  assert.equal(students.data.actionError, '原因太长了，请简短说明后再提交。')
  assert.equal(students.data.records[0].status, 1)
  await assert.rejects(request({ path: '/coach/checkin', method: 'POST',
    data: { bookingId: student.bookingId, scheduleId: scheduleIds[3], checkinType: 2, reason: '设备离线' },
  }), { code: 1003 })
  now += 2 * 86400000
  await students.submitMakeup()
  assert.match(students.data.actionError, /不在补核销窗口/)
  assert.equal(students.data.records[0].status, 1)
  now -= 2 * 86400000
  students.setReason({ detail: { value: '  现场设备离线  ' } })
  await students.submitMakeup()
  assert.equal(students.data.result.checkinType, 2)
  assert.equal(students.data.result.checkinReason, '现场设备离线')
  assert.equal(students.data.records[0].status, 3)
  assert.equal(students.data.rosterStats.checked, 1)
  await signIn()
  const detail = await mount('member/reservation', { id: student.bookingId })
  assert.equal(detail.data.checkinLabel, '异常补核销')
  assert.equal(detail.data.detail.checkinReason, '现场设备离线')
  assert.equal(detail.data.detail.checkinBy, coachId)
  await assert.rejects(request({ path: '/coach/schedule/today' }), { code: 1002 })
})

test('核销窗口包含前后 30 分钟及补核销 24 小时的正确端点', () => {
  const start = shanghaiTime(baseline)
  const halfHour = 1800000
  const day = 86400000
  assert.deepEqual([-halfHour - 1, -halfHour, halfHour, halfHour + 1, halfHour + day, halfHour + day + 1]
    .map((delta) => checkinType(start, baseline + delta)), [0, 1, 1, 2, 2, 0])
  assert.equal(scannedCode('classfit://checkin?code=CF8K2M9Q&bookingId=1847362910283746801'), 'CF8K2M9Q')
  assert.equal(scannedCode('evil://checkin?code=CF8K2M9Q'), null)
})

test('下单和支付页面分别复用 UUID v4 与请求体处理超时重试', async () => {
  const bookingId = '1847362910283746801'
  const orderNo = 'P20261203120000000001'
  let attempts = 0
  let payments = 0
  const calls = liveStub((options) => {
    if (options.path.startsWith('/card/list?')) return respond(options, { records: [], pages: 0 })
    if (options.path === '/booking/preview') return respond(options, { payAmount: 49, canBook: true })
    if (options.path === '/booking' && ++attempts === 3) return respond(options, {
      bookingId, paymentOrderNo: orderNo, needPay: true, expireTime: shanghaiTime(baseline + 900000),
    })
    if (options.path === '/payment/' + orderNo) return respond(options, {
      orderNo, bizType: 2, status: 0, amount: 49, bookingStatus: 0, expireTime: futureDeadline,
    })
    if (options.path === '/payment/mock-pay' && ++payments === 3) return respond(options, { orderNo, status: 1, bookingStatus: 1 })
    options.fail({ errMsg: 'request:fail timeout' })
  })
  const checkout = await mount('member/checkout', { scheduleId: scheduleIds[0] })
  await checkout.submit()
  assert.equal(checkout.data.retrying, true)
  await checkout.submit()
  const payment = await mount('member/payment', { orderNo })
  await payment.pay()
  assert.equal(payment.data.retrying, true)
  await payment.pay()
  assert.equal(payment.data.label, '已支付')
  const keys = []
  for (const path of ['/booking', '/payment/mock-pay']) {
    const writes = calls.filter((call) => call.path === path)
    assert.equal(writes.length, 3)
    const key = writes[0].header['Idempotency-Key']
    assert.match(key, uuid)
    assert.ok(writes.every((call) => call.header['Idempotency-Key'] === key))
    assert.ok(writes.every((call) => JSON.stringify(call.data) === JSON.stringify(writes[0].data)))
    keys.push(key)
  }
  assert.notEqual(keys[0], keys[1])
  assert.deepEqual(calls.find((call) => call.path === '/booking').data, { scheduleId: scheduleIds[0], source: 'miniapp' })
  assert.equal('Idempotency-Key' in calls.find((call) => call.path === '/booking/preview').header, false)
})

test('模拟支付 1404 后按查询结果更新收银台，关单后禁止再次支付', async () => {
  const orderNo = 'P20261203120000000001'
  let closed = false
  const calls = liveStub((options) => {
    if (options.path === '/payment/mock-pay') {
      closed = true
      return respond(options, null, 1404, '支付单已关闭')
    }
    respond(options, { orderNo, bizType: 2, status: closed ? 2 : 0, amount: 49, bookingStatus: closed ? 2 : 0,
      expireTime: closed ? null : shanghaiTime(baseline + 900000) })
  })
  const payment = await mount('member/payment', { orderNo })
  await payment.pay()
  assert.equal(payment.data.label, '已关闭')
  assert.equal(payment.data.bookingLabel, '已取消')
  assert.match(payment.data.error, /已关闭/)
  await payment.pay()
  assert.deepEqual(calls.map((call) => call.path), ['/payment/' + orderNo, '/payment/mock-pay', '/payment/' + orderNo])
})

const resumedBookingId = '1847362910283746801'
const resumedOrderNo = 'P20261203120000000001'
const futureDeadline = shanghaiTime(baseline + 900000)

function resumeResponse(options, fields, startTime = shanghaiTime(baseline + 3600000)) {
  const row = { id: resumedBookingId, status: 0, startTime }
  if (options.path.startsWith('/booking/my?')) return respond(options, { records: [row], pages: 1 })
  if (options.path === '/booking/' + resumedBookingId) {
    return respond(options, { ...row, schedule: { startTime: row.startTime },
      createTime: shanghaiTime(baseline), payment: { orderNo: resumedOrderNo, status: 0 } })
  }
  assert.equal(options.path, '/payment/' + resumedOrderNo)
  return respond(options, { orderNo: resumedOrderNo, bizType: 2, bizId: resumedBookingId,
    status: 0, amount: 49, bookingStatus: 0, ...fields })
}

async function resumeFromBookings() {
  const bookings = await mount('member/reservations')
  assert.equal(bookings.data.records[0].id, resumedBookingId)
  bookings.openPage(tap('/pages/member/reservation/index?id=' + bookings.data.records[0].id))
  const detailUrl = new URL(navigation.pop(), 'https://classfit.test')
  const detail = await mount('member/reservation', { id: detailUrl.searchParams.get('id') })
  detail.resumePayment()
  const paymentUrl = new URL(navigation.pop(), 'https://classfit.test')
  return mount('member/payment', { orderNo: paymentUrl.searchParams.get('orderNo') })
}

test('场次推后时刷新沿用查询原截止，提前时用查询新截止覆盖旧缓存', async () => {
  let startTime = shanghaiTime(baseline + 3600000)
  let expireTime = futureDeadline
  const calls = liveStub((options) => resumeResponse(options, { expireTime }, startTime))
  cacheDeadline(resumedOrderNo, futureDeadline)
  const payment = await resumeFromBookings()
  assert.equal(payment.data.deadline, futureDeadline)
  startTime = shanghaiTime(baseline + 7200000)
  await payment.refresh()
  assert.equal(payment.data.deadline, futureDeadline)
  assert.equal(payment.data.remaining, '00:15:00')
  assert.equal(quotedDeadline(resumedOrderNo), futureDeadline)

  startTime = shanghaiTime(baseline + 600000)
  expireTime = startTime
  await payment.refresh()
  assert.equal(payment.data.deadline, expireTime)
  assert.equal(payment.data.remaining, '00:10:00')
  assert.equal(quotedDeadline(resumedOrderNo), expireTime)
  assert.equal(payment.data.canSubmit, true)
  assert.deepEqual(calls.slice(-2).map(({ path }) => path), Array(2).fill('/payment/' + resumedOrderNo))
})

test('无缓存时刷新可用支付查询返回的截止时间恢复倒计时，使用校准后的时钟', async () => {
  let expireTime
  let writes = 0
  liveStub((options) => {
    if (options.path === '/payment/mock-pay') {
      writes++
      return respond(options, { status: 1, bookingStatus: 1 })
    }
    return resumeResponse(options, expireTime === undefined ? {} : { expireTime })
  }, 120000)
  const payment = await resumeFromBookings()
  await payment.pay()
  assert.equal(writes, 0)
  assert.equal(payment.data.deadline, '')
  assert.equal(payment.data.canSubmit, false)
  expireTime = futureDeadline
  await payment.refresh()
  assert.equal(payment.data.deadline, futureDeadline)
  assert.equal(payment.data.remaining, '00:13:00')
  assert.equal(payment.data.canSubmit, true)
  await payment.pay()
  assert.equal(writes, 1)
})

test('无缓存直接使用支付查询提供的有效截止时间', async () => {
  const calls = liveStub((options) => resumeResponse(options, { expireTime: futureDeadline }))
  assert.equal(quotedDeadline(resumedOrderNo), undefined)
  const payment = await resumeFromBookings()
  assert.equal(payment.data.deadline, futureDeadline)
  assert.equal(payment.data.remaining, '00:15:00')
  assert.equal(payment.data.canSubmit, true)
  assert.equal(calls.findLast(({ path }) => path.startsWith('/payment/')).path, '/payment/' + resumedOrderNo)
})

test('截止缺失、无效、到期或关单时禁用支付且不发请求', async () => {
  let fields = { expireTime: futureDeadline }
  let writes = 0
  liveStub((options) => {
    if (options.path === '/payment/mock-pay') {
      writes++
      return respond(options, {})
    }
    return resumeResponse(options, fields)
  })
  const payment = await resumeFromBookings()
  assert.equal(payment.data.canSubmit, true)
  assert.equal(quotedDeadline(resumedOrderNo), futureDeadline)
  for (const scenario of [
    {}, { expireTime: null }, { expireTime: '2026-02-30 12:00:00' }, { expireTime: 123 },
    { expireTime: shanghaiTime(baseline - 1000) }, { expireTime: shanghaiTime(baseline) },
    { bizType: 1, bookingStatus: null, expireTime: futureDeadline },
    { bookingStatus: 2, expireTime: futureDeadline },
    { status: 2, bookingStatus: 2, expireTime: futureDeadline },
  ]) {
    fields = scenario
    await payment.refresh()
    await payment.pay()
    assert.equal(writes, 0, JSON.stringify(scenario))
    assert.equal(payment.data.canSubmit, false, JSON.stringify(scenario))
  }
  assert.equal(payment.data.deadline, '')
  assert.equal(quotedDeadline(resumedOrderNo), undefined)
})

test('改期收紧后支付返回 1404，刷新采用已到期的新截止并禁止再次支付', async () => {
  let expireTime = futureDeadline
  let writes = 0
  liveStub((options) => {
    if (options.path === '/payment/mock-pay') {
      writes++
      expireTime = shanghaiTime(baseline + 600000)
      now = baseline + 601000
      return respond(options, null, 1404, '支付单状态异常，请刷新后重试')
    }
    return resumeResponse(options, { expireTime })
  })
  const payment = await resumeFromBookings()
  await payment.pay()
  assert.equal(payment.data.expired, true)
  assert.equal(payment.data.deadline, expireTime)
  assert.equal(quotedDeadline(resumedOrderNo), expireTime)
  assert.equal(payment.data.canSubmit, false)
  await payment.pay()
  assert.equal(writes, 1)
})

test('服务端对时失败时即使有截止时间也不发出支付请求', async () => {
  const calls = liveStub((options) => {
    if (options.path === '/common/time') return respond(options, null, 1500, '服务端对时失败')
    return resumeResponse(options, { expireTime: futureDeadline })
  }, null)
  const payment = await resumeFromBookings()
  assert.equal(payment.data.deadline, futureDeadline)
  assert.equal(payment.data.clockReady, false)
  assert.equal(payment.data.canSubmit, false)
  await payment.pay()
  assert.equal(calls.some(({ method }) => method === 'POST'), false)
})

test('支付提交在等待响应期间到期时拦截自动和手动重试', async () => {
  let writes = 0
  liveStub((options) => {
    if (options.path === '/payment/mock-pay') {
      writes++
      now = baseline + 900000
      return options.fail({ errMsg: 'request:fail timeout' })
    }
    return resumeResponse(options, { expireTime: futureDeadline })
  })
  const payment = await resumeFromBookings()
  await payment.pay()
  await payment.pay()
  assert.equal(writes, 1)
  assert.equal(payment.data.canSubmit, false)
})

test('请求替身核对支付失败与待支付超时关单', async () => {
  await signIn()
  const result = await request({ path: '/booking', method: 'POST', data: { scheduleId: scheduleIds[0], source: 'miniapp' } })
  const pending = await request({ path: '/payment/' + result.paymentOrderNo })
  assert.equal(pending.expireTime, result.expireTime)
  const path = '/payment/mock-pay'
  await assert.rejects(request({ path, method: 'POST', data: { orderNo: result.paymentOrderNo, mockResult: 'fail' } }), { code: 1404 })
  now = timestamp(result.expireTime) + 1000
  await assert.rejects(request({ path, method: 'POST', data: { orderNo: result.paymentOrderNo } }), { code: 1404 })
  const query = await request({ path: '/payment/' + result.paymentOrderNo })
  assert.equal(query.status, 2)
  assert.equal(query.bookingStatus, 2)
  assert.equal(query.expireTime, null)
})

test('第二轮支付预设可在同一订单失败后支付，或依据服务端截止自动关单', async () => {
  await signIn()
  env.MOCK_TRANSACTION_SCENARIO = 'payment-failure'
  const checkout = await mount('member/checkout', { scheduleId: scheduleIds[0] })
  await checkout.submit()
  const orderNo = checkout.data.result.paymentOrderNo
  const payment = await mount('member/payment', { orderNo })
  await payment.pay()
  assert.match(payment.data.error, /模拟支付失败/)
  assert.equal(payment.data.order.orderNo, orderNo)
  assert.equal(payment.data.canSubmit, true)
  await payment.pay()
  assert.equal(payment.data.label, '已支付')

  env.MOCK_TRANSACTION_SCENARIO = 'payment-expiry'
  const shortCheckout = await mount('member/checkout', { scheduleId: scheduleIds[1] })
  await shortCheckout.submit()
  const shortPayment = await mount('member/payment', { orderNo: shortCheckout.data.result.paymentOrderNo })
  assert.equal(shortPayment.data.remaining, '00:00:30')
  now += 30000
  await shortPayment.refresh()
  assert.equal(shortPayment.data.label, '已关闭')
  assert.equal(shortPayment.data.canSubmit, false)
})
