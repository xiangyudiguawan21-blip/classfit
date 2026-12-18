const assert = require('node:assert/strict')
const { beforeEach, afterEach, test } = require('node:test')
const fs = require('node:fs')
const path = require('node:path')
const env = require('../config/env')
const { login, register } = require('../services/auth')
const { request, createRequest } = require('../services/request')
const { clearSession, saveSession } = require('../services/session')
const { syncClock } = require('../services/clock')
const { timestamp, shanghaiTime } = require('../services/transaction-time')
const { subscribe } = require('../services/subscriptions')

const realNow = Date.now
const initialNow = timestamp('2026-12-05 10:00:00')
const memberId = '1847362910283746305'
const scheduleId = '1847362910283746701'
const fullId = '1847362910283746706'
const demoCard = '1847362910283747101'
const completeId = '1847362910283746704'
const couponId = '1847362910283746901'
const courseId = '1847362910283746601'
const coachId = '1847362910283746401'
const testAccount = (id, role) => ({ userId: id, role, token: 'test-token', nickname: '联调替身' })

let now, mounted, modalQueue, navigation, badges, storage

beforeEach(() => {
  now = initialNow
  Date.now = () => now
  const mockRoot = path.join(__dirname, '../mock') + path.sep
  for (const file of Object.keys(require.cache)) if (file.startsWith(mockRoot)) delete require.cache[file]
  Object.assign(env, { USE_MOCK: true, BASE_URL: '', SUBSCRIBE_TEMPLATE_IDS: {} })
  mounted = []
  modalQueue = []
  navigation = []
  badges = []
  storage = new Map()
  global.wx = {
    getStorageSync: (key) => storage.get(key),
    setStorageSync: (key, value) => storage.set(key, value),
    removeStorageSync: (key) => storage.delete(key),
    navigateTo: ({ url }) => navigation.push(url),
    redirectTo: ({ url }) => navigation.push(url),
    switchTab: ({ url }) => navigation.push(url),
    setTabBarBadge: (badge) => badges.push(badge.text),
    removeTabBarBadge: () => badges.push(''),
    showToast() {},
    showModal(options) { options.success({ confirm: Boolean(modalQueue.shift()) }) },
    request() { assert.fail('离线请求不应调用真实网络') },
  }
  clearSession()
})

afterEach(() => {
  for (const page of mounted) page.onHide?.()
  clearSession()
  Date.now = realNow
})

const signin = (role = 0) => login({ phone: role === 0 ? '13800000003' : '13800000002', password: 'ClassFit@123' })
const post = (path, data) => request({ path, method: 'POST', data })
const read = (path, query) => request({ path, query })
const operation = (path, data) => createRequest({ path, method: 'POST', data })
const event = (dataset, value) => ({ currentTarget: { dataset }, detail: { value } })

async function mount(route, options = {}) {
  const id = require.resolve('../pages/' + route + '/index')
  delete require.cache[id]
  let definition
  global.Page = (page) => { definition = page }
  require(id)
  const page = { ...definition, data: structuredClone(definition.data), setData(data) {
    for (const [key, value] of Object.entries(data)) {
      const parts = key.split('.')
      const item = parts.slice(0, -1).reduce((parent, part) => parent[part], this.data)
      item[parts.at(-1)] = value
    }
  } }
  mounted.push(page)
  page.onLoad?.(options)
  await page.onShow?.()
  return page
}

function switchToStub(handler, account = testAccount(memberId, 0)) {
  env.USE_MOCK = false
  env.BASE_URL = 'https://classfit.test'
  saveSession(account, 'password')
  const calls = []
  wx.request = (options) => {
    const call = { ...options, path: options.url.slice(env.BASE_URL.length) }
    calls.push(call)
    if (call.path === '/common/time') return reply(call, { timestamp: now })
    handler(call)
  }
  return calls
}

function reply(call, data, code = 0, msg = 'ok') {
  call.success({ statusCode: 200, data: { code, msg, data } })
}

test('我的预约按下单时间倒序，服务端后页的最新下单也排到首位', async () => {
  const newerClass = { id: '1', status: 1, startTime: '2026-12-12 19:30:00', createTime: '2026-12-08 12:00:00' }
  const newerBooking = { id: '2', status: 1, startTime: '2026-12-10 19:30:00', createTime: '2026-12-09 21:00:00' }
  const oldBookings = Array.from({ length: 10 }, (_, index) => ({ ...newerClass,
    id: String(index + 3), createTime: '2026-12-07 12:00:00' }))
  const calls = switchToStub((call) => {
    if (call.path === '/notification/unread-count') return reply(call, { total: 0 })
    assert.match(call.path, /^\/booking\/my\?/)
    const params = new URLSearchParams(call.path.split('?')[1])
    assert.equal(params.get('pageSize'), '100')
    reply(call, { records: params.get('page') === '1' ? [newerClass, ...oldBookings] : [newerBooking], pages: 2, total: 12 })
  })
  const list = await mount('member/reservations')
  assert.deepEqual(list.data.records.slice(0, 2).map(({ id }) => id), ['2', '1'])
  assert.equal(list.data.records.length, 10)
  assert.equal(list.data.more, true)
  const requests = calls.length
  await list.loadMore()
  assert.equal(list.data.records.length, 12)
  assert.equal(list.data.more, false)
  assert.equal(calls.length, requests)
})

test('满员场次入口加入候补，进入排位页，递补转预约并从支付单读取独立截止', async () => {
  await signin()
  await syncClock()
  const session = await mount('member/session', { id: fullId })
  assert.equal(session.data.canJoin, true)
  await session.joinWaitlist()
  const row = session.data.waitlist
  assert.equal(row.position, 1)
  assert.equal(navigation.at(-1), '/pages/member/waitlist/index?id=' + row.waitlistId)
  const page = await mount('member/waitlist', { id: row.waitlistId })
  assert.equal(page.data.records[0].label, '候补中')
  session.onHide()
  now += 45000
  await page.poll()
  const locked = page.data.records[0]
  assert.equal(locked.label, '待确认')
  assert.ok(!locked.convertedBookingId)
  assert.equal(locked.remaining, '00:10:00')
  assert.equal(locked.canConfirm, true)
  modalQueue.push(true)
  await page.confirm(event({ id: row.waitlistId }))
  assert.ok(page.data.records[0].convertedBookingId)
  assert.equal(page.data.records[0].label, '已转正')
  const cashierUrl = navigation.at(-1)
  assert.match(cashierUrl, /\/member\/payment\//)
  const cashier = await mount('member/payment', { orderNo: cashierUrl.split('orderNo=')[1] })
  assert.equal(cashier.data.remaining, '00:15:00')
  assert.equal(cashier.data.canSubmit, true)
})

test('候补锁位退出顺延，超时释放，并拒绝已转正候补退出', async () => {
  await signin()
  const one = await post('/waitlist', { scheduleId: fullId })
  await assert.rejects(post('/waitlist', { scheduleId: fullId }), { code: 1301 })
  const two = await register({ phone: '13800000004', password: 'ClassFit@123' })
  assert.ok(two.userId)
  const second = await post('/waitlist', { scheduleId: fullId })
  assert.equal(second.position, 2)
  await signin()
  now += 45000
  assert.equal((await read('/waitlist/position/' + fullId)).status, 1)
  const abandoned = await request({ path: '/waitlist/' + one.waitlistId, method: 'DELETE' })
  assert.equal(abandoned.nextWaitlistNotified, true)
  await login({ phone: '13800000004', password: 'ClassFit@123' })
  const lock = await read('/waitlist/position/' + fullId)
  assert.equal(lock.waitlistId, second.waitlistId)
  assert.equal(lock.status, 1)
  const confirmation = operation('/waitlist/' + second.waitlistId + '/confirm', {})
  const result = await confirmation()
  assert.equal((await confirmation()).bookingId, result.bookingId)
  await assert.rejects(request({ path: '/waitlist/' + second.waitlistId, method: 'DELETE' }), { code: 1405 })
  assert.equal((await read('/waitlist/my')).records[0].convertedBookingId, result.bookingId)
})

test('候补锁位受开课时间截断，超时后不能转正，并回补库存', async () => {
  await signin()
  const { schedules } = require('../mock/catalog')
  const row = schedules.find((item) => item.id === fullId)
  row.startTime = shanghaiTime(now + 180000)
  const joined = await post('/waitlist', { scheduleId: fullId })
  now += 45000
  assert.equal((await read('/waitlist/position/' + fullId)).expireAt, row.startTime)
  now += 180000
  await assert.rejects(post('/waitlist/' + joined.waitlistId + '/confirm', {}), { code: 1303 })
  assert.equal((await read('/waitlist/my')).records[0].status, 3)
  assert.equal(row.bookedCount, 0)
})

test('购卡走同一模拟收银台，卡片生效并显示购卡、扣次、退次流水', async () => {
  await signin()
  const cards = await mount('member/cards')
  await cards.buy()
  const purchase = cards.data.purchase
  assert.equal(purchase.cardStatus, 0)
  assert.equal(purchase.needPay, true)
  const order = await read('/payment/' + purchase.paymentOrderNo)
  assert.equal(order.bizType, 1)
  assert.equal(order.expireTime, null)
  const cardBefore = await mount('member/card', { id: purchase.cardId })
  assert.equal(cardBefore.data.canResume, true)
  const cashier = await mount('member/payment', { orderNo: purchase.paymentOrderNo })
  assert.equal(cashier.data.cardPurchase, true)
  assert.equal(cashier.data.deadline, purchase.payExpireTime)
  await cashier.pay()
  assert.equal(cashier.data.cardLabel, '可用')
  const checkout = await mount('member/checkout', { scheduleId })
  const selected = checkout.cards.findIndex((item) => item.id === purchase.cardId) + 1
  await checkout.choose(event({}, String(selected)))
  await checkout.submit()
  assert.equal(checkout.data.result.deductCredits, 1)
  await post('/booking/' + checkout.data.result.bookingId + '/cancel', { confirmPenalty: true })
  // 首日场次距现在 18h，另约 30h 场次验证免费退次。
  const later = await post('/booking', { scheduleId: '1847362910283746702', cardId: purchase.cardId, source: 'miniapp' })
  const cancelled = await post('/booking/' + later.bookingId + '/cancel', { confirmPenalty: false })
  assert.equal(cancelled.refundCredits, 1)
  const history = await mount('member/card-deductions', { cardId: purchase.cardId })
  assert.deepEqual(history.data.records.map((row) => row.type), [2, 1, 1, 6])
  const detail = await read('/card/' + purchase.cardId)
  assert.equal(detail.remainCredits, 9)
  assert.equal(detail.recentDeductions.length, 4)
})

test('领取券、显示门槛与不适用原因，预结算传用户券 ID，取消原路返券', async () => {
  await signin()
  const coupons = await mount('member/coupons')
  await coupons.receive(event({ id: couponId }))
  await coupons.receive(event({ id: '1847362910283746902' }))
  await coupons.switchList(event({ mine: 'yes' }))
  assert.equal(coupons.data.records.length, 2)
  const checkout = await mount('member/checkout', { scheduleId })
  assert.deepEqual(checkout.data.couponOptions, ['不使用优惠券', '满 39 减 10 · 减 ¥10'])
  assert.match(checkout.data.unusable[0].reason, /未达门槛/)
  const held = coupons.data.records.find((row) => row.couponId === couponId)
  await checkout.chooseCoupon(event({}, '1'))
  assert.equal(checkout.payload().userCouponId, held.id)
  assert.equal(checkout.data.preview.payAmount, 39)
  await checkout.choose(event({}, '1'))
  assert.equal(checkout.data.couponSelected, 0)
  assert.deepEqual(checkout.data.couponOptions, ['不使用优惠券'])
  await checkout.chooseCoupon(event({}, '1'))
  assert.equal(checkout.data.couponSelected, 0)
  assert.ok(checkout.payload().cardId)
  assert.equal(checkout.payload().userCouponId, undefined)
  await checkout.choose(event({}, '0'))
  await checkout.chooseCoupon(event({}, '1'))
  assert.equal(checkout.data.preview.payAmount, 39)
  await checkout.submit()
  const result = checkout.data.result
  assert.equal(result.couponDiscount, 10)
  assert.equal((await read('/coupon/my', { status: 1 })).records[0].id, held.id)
  const cancel = await post('/booking/' + result.bookingId + '/cancel', { confirmPenalty: false })
  assert.equal(cancel.couponReturned, true)
  assert.equal((await read('/coupon/my', { status: 0 })).records.length, 2)
})

test('仅已完成可评价，一单一评，待审核评价仅自己可见', async () => {
  await signin()
  const booking = (await read('/booking/my')).records.find((row) => row.scheduleId === completeId)
  const bookingId = booking.id
  await assert.rejects(post('/review', { bookingId, rating: 5 }), { code: 1003 })
  const page = await mount('member/reservation', { id: bookingId })
  await signin(1)
  await post('/coach/checkin', { scheduleId: completeId, checkinCode: booking.checkinCode, checkinType: 1 })
  await signin()
  await page.refresh()
  assert.equal(page.data.detail.canReview, true)
  const review = await mount('member/review', { bookingId })
  await review.submit()
  assert.match(review.data.error, /1–5/)
  review.rate(event({ rating: 5 }))
  review.pickTag(event({ tag: '讲解清楚' }))
  review.pickTag(event({ tag: '氛围好' }))
  review.toggle(event({}, true))
  await review.submit()
  assert.match(review.data.notice, /等待审核/)
  await assert.rejects(post('/review', { bookingId, rating: 5 }), { code: 1203 })
  const mine = await mount('member/reviews')
  assert.equal(mine.data.records[0].stateLabel, '待审核')
  assert.deepEqual(mine.data.records[0].tags, ['氛围好', '讲解清楚'])
  const publicList = await request({ path: '/review/list', query: { courseId }, auth: false })
  assert.equal(publicList.records.length, 1)
  assert.equal(publicList.records[0].isMine, false)
  assert.equal((await read('/booking/' + bookingId)).canReview, false)
})

test('第四轮会员资产场景展示卡余额、共用扣退次流水和优惠券开单', async () => {
  env.MOCK_TRANSACTION_SCENARIO = 'assets-visual'
  try {
    await signin()
    const cards = await mount('member/cards')
    assert.deepEqual(cards.data.records.map((row) => row.statusLabel), ['已过期', '可用'])
    const detail = await mount('member/card', { id: demoCard })
    const history = await mount('member/card-deductions', { cardId: demoCard })
    assert.equal(detail.data.card.remainCredits, 9)
    assert.deepEqual(detail.data.card.recentDeductions, history.data.records)
    assert.deepEqual(history.data.records.map((row) => row.changeLabel), ['-1 次', '+1 次', '-1 次', '+10 次'])

    const wallet = await mount('member/coupons', { mine: '1' })
    assert.equal(wallet.data.recordTotal, 1)
    const [available] = wallet.data.records
    await wallet.useCoupon(event({ id: available.id }))
    assert.equal(navigation.at(-1), '/pages/member/booking/index')
    const checkout = await mount('member/checkout', { scheduleId })
    assert.equal(checkout.payload().userCouponId, available.id)
    assert.equal(checkout.data.preview.payAmount, 39)
    assert.equal((await mount('member/checkout', { scheduleId })).payload().userCouponId, undefined)
    await wallet.switchList(event({ tab: 'inactive' }))
    assert.equal(wallet.data.records[0].statusLabel, '已用')
    await wallet.filter(event({ field: 'status' }, '1'))
    assert.equal(wallet.data.records[0].statusLabel, '已过期')
    await wallet.switchList(event({ tab: 'center' }))
    const offer = wallet.data.records.find((row) => row.canReceive)
    await wallet.receive(event({ id: offer.id }))
    await wallet.switchList(event({ tab: 'available' }))
    assert.equal(wallet.data.recordTotal, 2)
  } finally { env.MOCK_TRANSACTION_SCENARIO = 'standard' }
})

test('第四轮空态 Mock 无会员卡、扣退次流水和本人券，仍可生成购卡单', async () => {
  env.MOCK_TRANSACTION_SCENARIO = 'assets-empty'
  try {
    await signin()
    const cards = await mount('member/cards')
    assert.deepEqual(cards.data.records, [])
    assert.deepEqual((await mount('member/card-deductions')).data.records, [])
    assert.deepEqual((await mount('member/coupons', { mine: '1' })).data.records, [])
    await cards.buy(event({ type: 2 }))
    cards.viewPurchase()
    assert.equal(cards.data.purchase.type, 2)
    assert.equal(navigation.at(-1), '/pages/member/payment/index?orderNo=' + cards.data.purchase.paymentOrderNo)
  } finally { env.MOCK_TRANSACTION_SCENARIO = 'standard' }
})

test('站内消息支持未读、单条及全量已读和预约跳转', async () => {
  await signin()
  const row = await post('/booking', { scheduleId, cardId: demoCard, source: 'miniapp' })
  const messages = await mount('member/messages')
  assert.equal(messages.data.total, 2)
  assert.equal(badges.at(-1), '2')
  const first = messages.data.records.find((record) => record.bizId === row.bookingId)
  await messages.readMessage(event({ id: first.id }))
  assert.equal(messages.data.total, 1)
  await messages.openRelated(event({ id: first.id }))
  assert.equal(navigation.at(-1), '/pages/member/reservation/index?id=' + row.bookingId)
  await messages.markAll()
  assert.equal(messages.data.total, 0)
  assert.equal(badges.at(-1), '')
  await messages.authorize(event({ group: 'waitlist' }))
  assert.match(messages.data.notice, /已授权 1 项/)
})

test('真实请求替身验证微信模板映射、授权拒绝结果和未配置时的降级', async () => {
  const calls = switchToStub((call) => reply(call, { subscribed: ['CLASS_REMIND'], rejected: ['BOOKING_RESULT'] }))
  await assert.rejects(subscribe(['CLASS_REMIND'], 'booking'), /模板尚未配置/)
  assert.equal(calls.length, 0)
  env.SUBSCRIBE_TEMPLATE_IDS = { CLASS_REMIND: 'wechat-class-remind', BOOKING_RESULT: 'wechat-booking-result' }
  wx.requestSubscribeMessage = ({ tmplIds, success }) => {
    assert.deepEqual(tmplIds, ['wechat-class-remind', 'wechat-booking-result'])
    success({ 'wechat-class-remind': 'accept', 'wechat-booking-result': 'reject' })
  }
  const result = await subscribe(['CLASS_REMIND', 'BOOKING_RESULT'], 'booking')
  assert.deepEqual(result.rejected, ['BOOKING_RESULT'])
  assert.deepEqual(calls[0].data, { templateIds: ['CLASS_REMIND', 'BOOKING_RESULT'], scene: 'booking', results: ['accept', 'reject'] })
  wx.requestSubscribeMessage = ({ fail }) => fail()
  await assert.rejects(subscribe(['CLASS_REMIND'], 'booking'), /仍可在消息中心/)
  assert.equal(calls.length, 1)
})

test('教练草稿保存、编辑、撤回、驳回和重提，上架前后分别核对会员目录', async () => {
  await signin(1)
  const form = await mount('coach/course')
  form.input(event({ field: 'name' }, '测试力量课'))
  await form.save()
  const id = form.data.course.id
  assert.equal(form.data.course.version, 0)
  assert.equal(form.data.course.status, 0)
  form.input(event({ field: 'name' }, '力量进阶'))
  await form.save()
  assert.equal(form.data.course.version, 1)
  await form.submit()
  assert.equal(form.data.editable, false)
  await form.withdraw()
  assert.equal(form.data.course.auditStatus, 0)
  assert.equal(form.data.editable, true)
  await form.submit()
  const { auditCourse, publishCourse } = require('../mock/coach-courses')
  auditCourse(id, false, '请补充课程介绍')
  await form.refresh()
  assert.equal(form.data.course.auditRemark, '请补充课程介绍')
  form.input(event({ field: 'description' }, '杠铃基础训练'))
  await form.save()
  await form.submit()
  auditCourse(id, true)
  await form.refresh()
  assert.equal(form.data.course.auditStatus, 2)
  assert.equal(form.data.course.status, 0)
  await signin()
  assert.equal((await read('/course/list', { keyword: '力量进阶' })).total, 0)
  await assert.rejects(read('/course/' + id), { code: 1003 })
  publishCourse(id)
  assert.equal((await read('/course/list', { keyword: '力量进阶' })).records[0].id, id)
  assert.equal((await read('/course/' + id)).status, 1)
  await assert.rejects(read('/coach/course/' + id), { code: 1002 })
})

test('请求替身核对教练乐观锁冲突后重拉详情，提交与撤回均带最新版本号', async () => {
  let version = 3
  let auditStatus = 0
  let withdrawConflict = true
  const id = courseId
  const details = () => ({ id, name: '力量进阶', type: 4, difficulty: 2, durationMinutes: 60, auditStatus, status: 0, version })
  const calls = switchToStub((call) => {
    if (call.method === 'GET') return reply(call, details())
    assert.equal('price' in (call.data || {}), false)
    if (call.path === '/coach/course' && call.method === 'PUT') {
      assert.equal(call.data.id, id)
      assert.equal(call.data.version, 3)
      version = 4
      return reply(call, null, 1208, '系统繁忙')
    }
    if (call.path.endsWith('/submit')) {
      assert.deepEqual(call.data, { version: 4 })
      auditStatus = 1
    } else {
      assert.ok(call.path.endsWith('/withdraw'))
      if (withdrawConflict) {
        assert.deepEqual(call.data, { version: 5 })
        withdrawConflict = false
        version = 6
        return reply(call, null, 1208, '系统繁忙')
      }
      assert.deepEqual(call.data, { version: 6 })
      auditStatus = 0
    }
    version += 1
    reply(call, details())
  }, testAccount('1847362910283746302', 1))
  const page = await mount('coach/course', { id })
  page.input(event({ field: 'name' }, '更新名称'))
  await page.save()
  assert.match(page.data.error, /版本已变化/)
  assert.equal(page.data.course.version, 4)
  await page.submit()
  assert.equal(page.data.course.auditStatus, 1)
  assert.equal(page.data.course.version, 5)
  await page.withdraw()
  assert.match(page.data.error, /版本已变化/)
  assert.equal(page.data.course.version, 6)
  await page.withdraw()
  assert.equal(page.data.course.auditStatus, 0)
  assert.equal(page.data.course.version, 7)
  assert.ok(calls.every((call) => !call.path.startsWith('/api/')))
})

test('请求替身核对候补确认、购卡、领券超时重试复用各自 UUID', async () => {
  const writes = ['/waitlist/1847362910283747201/confirm', '/card/purchase', '/coupon/receive']
  const seen = new Map()
  const calls = switchToStub((call) => {
    const count = seen.get(call.path) || 0
    seen.set(call.path, count + 1)
    if (count < 2) return call.fail({ errMsg: 'request:fail timeout' })
    reply(call, { id: demoCard })
  })
  const keys = []
  for (const write of writes) {
    const run = operation(write, {})
    await assert.rejects(run(), { timeout: true })
    await run()
    const attempts = calls.filter((call) => call.path === write)
    const key = attempts[0].header['Idempotency-Key']
    assert.match(key, /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i)
    assert.equal(attempts.length, 3)
    assert.ok(attempts.every((call) => call.header['Idempotency-Key'] === key))
    keys.push(key)
  }
  assert.equal(new Set(keys).size, 3)
})

test('小程序注册页具备 JS、JSON、WXML，Batch 2 入口均指向已注册页面', () => {
  const root = path.join(__dirname, '..')
  const registered = new Set(require('../app.json').pages)
  for (const route of registered) {
    for (const extension of ['.js', '.json', '.wxml']) {
      assert.ok(fs.existsSync(path.join(root, route + extension)), route + extension)
    }
    const wxml = fs.readFileSync(path.join(root, route + '.wxml'), 'utf8')
    for (const match of wxml.matchAll(/data-url="\/(pages\/[\w/-]+\/index)(?:[?"])/g)) assert.ok(registered.has(match[1]), match[1])
  }
})

test('购卡超时后关单且会员卡不生效，会员之间不能查看彼此卡与支付单', async () => {
  await signin()
  const start = operation('/card/purchase', { type: 2, channel: 1 })
  const purchase = await start()
  assert.equal((await start()).cardId, purchase.cardId)
  await register({ phone: '13800000007', password: 'ClassFit@123' })
  await assert.rejects(read('/card/' + purchase.cardId), { code: 1002 })
  await assert.rejects(read('/payment/' + purchase.paymentOrderNo), { code: 1002 })
  await signin()
  now += 16 * 60000
  await assert.rejects(post('/payment/mock-pay', { orderNo: purchase.paymentOrderNo, channel: 1 }), { code: 1404 })
  assert.equal((await read('/payment/' + purchase.paymentOrderNo)).status, 2)
  assert.equal((await read('/card/' + purchase.cardId)).status, 0)
})

test('候补入队与锁位不扣卡，确认时可用次卡直接转正', async () => {
  await signin()
  const before = (await read('/card/' + demoCard)).remainCredits
  const queued = await post('/waitlist', { scheduleId: fullId, cardId: demoCard })
  assert.equal((await read('/card/' + demoCard)).remainCredits, before)
  now += 45000
  const page = await mount('member/waitlist', { id: queued.waitlistId })
  await page.chooseAssets(event({ id: queued.waitlistId }))
  await page.chooseCard(event({}, '1'))
  assert.equal((await read('/card/' + demoCard)).remainCredits, before)
  modalQueue.push(true)
  await page.confirm(event({ id: queued.waitlistId }))
  assert.equal((await read('/card/' + demoCard)).remainCredits, before - 1)
  const converted = page.data.records[0].convertedBookingId
  assert.equal(navigation.at(-1), '/pages/member/reservation/index?id=' + converted)
  assert.equal((await read('/booking/' + converted)).payment, null)
})

test('教练新建草稿请求超时后可回列表核对，当前页不重复创建', async () => {
  const calls = switchToStub((call) => {
    assert.equal(call.path, '/coach/course')
    assert.equal(call.method, 'POST')
    call.fail({ errMsg: 'request:fail timeout' })
  }, testAccount('1847362910283746302', 1))
  const form = await mount('coach/course')
  form.input(event({ field: 'name' }, '待核实草稿'))
  await form.save()
  assert.equal(form.data.uncertain, true)
  assert.match(form.data.error, /我的课程/)
  await form.save()
  assert.equal(calls.length, 1)
})

test('第二轮截图预设支持三档结算金额和候补列表、三个独立详情及原预约', async () => {
  const scenario = env.MOCK_TRANSACTION_SCENARIO
  env.MOCK_TRANSACTION_SCENARIO = 'visual'
  try {
    await signin()
    const checkout = await mount('member/checkout', { scheduleId: '1847362910283746701' })
    assert.equal(checkout.data.payLabel, '49.00')
    assert.match(checkout.data.unusable[0].reason, /未达门槛/)
    await checkout.chooseCoupon(event({}, '1'))
    assert.equal(checkout.data.payLabel, '39.00')
    await checkout.choose(event({}, '1'))
    assert.equal(checkout.data.payLabel, '0.00')

    const list = await mount('member/waitlist')
    assert.equal(list.data.records.length, 3)
    const [expired, offered, queued] = [3, 1, 0].map((status) => list.data.records.find((row) => row.status === status))
    assert.ok(expired && offered && queued)
    const reservations = await mount('member/reservations')
    await reservations.chooseSection(event({ section: 1 }))
    const lockedCard = reservations.data.records.find(({ id }) => id === offered.id)
    assert.equal(lockedCard.statusLabel, '待确认')
    assert.equal(lockedCard.tone, 'warn')
    assert.match(lockedCard.url, /\/waitlist\/index\?id=/)
    list.openRecord(event({ id: queued.id }))
    assert.equal(navigation.at(-1), '/pages/member/waitlist/index?id=' + queued.id)
    const queuedPage = await mount('member/waitlist', { id: queued.id })
    assert.equal(queuedPage.data.records.length, 1)
    assert.equal(queuedPage.data.records[0].position, 2)
    modalQueue.push(true)
    await queuedPage.cancel(event({ id: queued.id }))
    assert.equal(queuedPage.data.records[0].label, '已退出')

    const expiredPage = await mount('member/waitlist', { id: expired.id })
    assert.equal(expiredPage.data.records[0].active, false)
    const offeredPage = await mount('member/waitlist', { id: offered.id })
    assert.equal(offeredPage.data.records[0].remaining, '00:10:00')
    modalQueue.push(true)
    await offeredPage.confirm(event({ id: offered.id }))
    const bookingId = offeredPage.data.records[0].convertedBookingId
    assert.match(bookingId, /^\d{19}$/)
    assert.equal(navigation.at(-1), '/pages/member/reservation/index?id=' + bookingId)
    assert.equal((await read('/booking/' + bookingId)).schedule.courseName, '基础瑜伽')
  } finally {
    env.MOCK_TRANSACTION_SCENARIO = scenario
  }
})

test('待支付购卡从服务端恢复跨设备续付与截止，过期不再显示入口', async () => {
  const deadline = shanghaiTime(now + 600000)
  let active = true
  const paymentOrderNo = 'P-fixture-cross-device'
  const card = () => ({ id: demoCard, name: '测试卡', type: 1, status: 0, totalCredits: 10, usedCredits: 0, remainCredits: 10,
    paymentOrderNo: active ? paymentOrderNo : null, payExpireTime: active ? deadline : null })
  switchToStub((call) => {
    if (call.path === '/card/' + demoCard) return reply(call, card())
    if (call.path === '/payment/' + paymentOrderNo) return reply(call, { bizType: 1, bizId: demoCard, status: active ? 0 : 2, cardStatus: 0, amount: 399 })
    if (call.path === '/notification/unread-count') return reply(call, { total: 0 })
    if (call.path.startsWith('/card/list')) return reply(call, { records: [card()], pages: 1, total: 1 })
    assert.fail('Unexpected request: ' + call.path)
  })
  const { storedCardOrder, cacheCardOrder, cacheDeadline, quotedDeadline } = require('../services/booking-state')
  assert.equal(storedCardOrder(demoCard), undefined)
  const detail = await mount('member/card', { id: demoCard })
  assert.equal(detail.data.canResume, true)
  assert.equal(storedCardOrder(demoCard), paymentOrderNo)
  assert.equal(quotedDeadline(paymentOrderNo), deadline)
  detail.resume()
  assert.equal(navigation.at(-1), '/pages/member/payment/index?orderNo=' + paymentOrderNo)
  cacheCardOrder(demoCard, null)
  cacheDeadline(paymentOrderNo, null)
  const cashier = await mount('member/payment', { orderNo: paymentOrderNo })
  assert.equal(cashier.data.deadline, deadline)
  assert.equal(cashier.data.remaining, '00:10:00')
  assert.equal(cashier.data.canSubmit, true)
  active = false
  await detail.refresh()
  assert.equal(detail.data.canResume, false)
  assert.equal(quotedDeadline(paymentOrderNo), undefined)
})
