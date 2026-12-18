const assert = require('node:assert/strict')
const { test } = require('node:test')
const { login, register } = require('../services/auth')
const { request, createRequest } = require('../services/request')
const { saveSession } = require('../services/session')
const { timestamp, shanghaiTime, countdown } = require('../services/transaction-time')
const env = require('../config/env')

test('两个成员各自付款后才成团，个人超时和活动结束分别关单', async (t) => {
  const previousMock = env.USE_MOCK
  env.USE_MOCK = true
  const original = Date.now
  let now = timestamp('2026-12-05 10:00:00')
  Date.now = () => now
  t.after(() => { Date.now = original; env.USE_MOCK = previousMock })
  const store = new Map()
  global.wx = { getStorageSync: (key) => store.get(key), setStorageSync: (key, value) => store.set(key, value) }
  const leader = await login({ phone: '13800000003', password: 'ClassFit@123' })
  const open = (scheduleId) => createRequest({ path: '/group-buy', method: 'POST', data: { scheduleId } })
  const get = (id) => request({ path: '/group-buy/' + id })
  const pay = (orderNo) => request({ path: '/payment/mock-pay', method: 'POST', data: { orderNo } })
  const create = open('1847362910283746701')
  const group = await create()
  assert.equal((await create()).groupBuyId, group.groupBuyId)
  assert.match(group.paymentOrderId, /^\d{19}$/)
  const payTime = group.payExpireTime
  assert.ok(timestamp(group.expireTime) > timestamp(payTime))
  let detail
  global.Page = (definition) => { detail = { ...definition, data: { ...definition.data },
    setData(values) { Object.assign(this.data, values) } } }
  require('../pages/member/group/index')
  detail.onLoad({ id: group.groupBuyId })
  await detail.refresh()
  assert.equal(detail.data.activity, countdown(group.expireTime, now))
  assert.equal(detail.data.personal, countdown(payTime, now))
  assert.notEqual(detail.data.activity, detail.data.personal)
  assert.equal(detail.data.canPay, true)
  await pay(group.paymentOrderNo)
  await detail.refresh()
  assert.ok(detail.data.activity)
  assert.equal(detail.data.personal, '')
  assert.equal(detail.data.canPay, false)
  now += 60000
  const other = await register({ phone: '13800000062', password: 'ClassFit@123' })
  const join = (id) => createRequest({ path: '/group-buy/' + id + '/join', method: 'POST', data: {} })()
  const member = await join(group.groupBuyId)
  assert.notEqual(member.payExpireTime, payTime)
  const pending = await get(group.groupBuyId)
  assert.equal(pending.status, 0)
  assert.equal(pending.paidCount, 1)
  assert.ok(pending.members.every(({ bookingId }) => !bookingId))
  const order = await request({ path: '/payment/' + member.paymentOrderNo })
  assert.equal(order.bizType, 3)
  assert.equal(order.expireTime, null)
  await pay(member.paymentOrderNo)
  const formed = await get(group.groupBuyId)
  assert.equal(formed.status, 1)
  assert.ok(formed.members.every(({ bookingId }) => /^\d{19}$/.test(bookingId)))

  saveSession(leader, 'password')
  const next = await open('1847362910283746702')()
  await pay(next.paymentOrderNo)
  saveSession(other, 'password')
  const unpaid = await join(next.groupBuyId)
  now = timestamp(unpaid.payExpireTime) + 1000
  assert.equal((await get(next.groupBuyId)).status, 0)
  assert.equal((await get(next.groupBuyId)).members[1].status, 2)
  await assert.rejects(pay(unpaid.paymentOrderNo), { code: 1404 })
  now = timestamp(next.expireTime)
  const ended = await get(next.groupBuyId)
  assert.equal(ended.status, 2)
  assert.equal(ended.members[0].status, 3)
  await assert.rejects(join(next.groupBuyId), { code: 1403 })
})

test('拼团收银台请求替身核对审核状态和双时钟，并保留超时前的参团幂等键', async (t) => {
  const original = Date.now
  const originalEnv = { ...env }
  let now = timestamp('2026-12-05 10:00:00')
  Date.now = () => now
  t.after(() => { Date.now = original; Object.assign(env, originalEnv) })
  Object.assign(env, { BASE_URL: 'https://classfit.test', USE_MOCK: false })
  const userId = '1847362910283746305'
  const paymentOrderId = '1847362910300000001'
  const groupBuyId = '1847362910300000002'
  const orderNo = 'P2026120510000060001'
  const payExpireTime = shanghaiTime(now + 900000)
  const expireTime = shanghaiTime(now + 7200000)
  const calls = []
  global.wx.request = (options) => {
    const path = options.url.slice(env.BASE_URL.length)
    calls.push({ ...options, path })
    if (path.endsWith('/join') && calls.filter((call) => call.path.endsWith('/join')).length < 3) {
      return options.fail({ errMsg: 'request:fail timeout' })
    }
    const data = path === '/common/time' ? { timestamp: now } : path.startsWith('/payment/') ?
      { orderNo, status: 0, bizType: 3, expireTime: null } :
      { id: groupBuyId, status: 0, expireTime, members: [{ userId, status: 0, paid: false, payExpireTime, paymentOrderId, paymentOrderNo: orderNo }] }
    options.success({ statusCode: 200, data: { code: 0, data } })
  }
  saveSession({ userId, role: 0, token: 'fixture' }, 'password')
  let page
  global.Page = (definition) => { page = { ...definition, setData(update) { Object.assign(this.data, update) } } }
  require('../pages/member/payment/index')
  page.onLoad({ orderNo, paymentOrderId, groupBuyId })
  await page.refresh()
  assert.equal(page.data.deadline, payExpireTime)
  assert.equal(page.data.groupDeadline, expireTime)
  assert.equal(page.data.remaining, '00:15:00')
  assert.equal(page.data.groupRemaining, '02:00:00')
  assert.equal(page.data.canSubmit, true)
  now = timestamp(payExpireTime)
  assert.equal(page.canPayAt(now), false)
  const join = createRequest({ path: '/group-buy/' + groupBuyId + '/join', method: 'POST', data: {} })
  await assert.rejects(join(), { timeout: true })
  await join()
  const keys = calls.filter((call) => call.path.endsWith('/join')).map((call) => call.header['Idempotency-Key'])
  assert.equal(new Set(keys).size, 1)
  assert.match(keys[0], /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i)
})
