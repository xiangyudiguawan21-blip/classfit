const assert = require('node:assert/strict')
const { beforeEach, afterEach, test } = require('node:test')
const env = require('../config/env')
const { login } = require('../services/auth')
const { clearSession } = require('../services/session')
const { request, createRequest } = require('../services/request')
const { timestamp, shanghaiTime } = require('../services/transaction-time')

const realNow = Date.now
const base = timestamp('2026-12-06 12:00:00')
const read = (path, query) => request({ path, query })
const post = (path, data) => request({ path, method: 'POST', data })

beforeEach(async () => {
  Date.now = () => base
  for (const key of ['training-drafts', 'training', 'points', 'transport', 'catalog', 'booking', 'reservations',
    'assets', 'waitlist', 'groups', 'notifications', 'reviews', 'coach-courses']) {
    delete require.cache[require.resolve('../mock/' + key)]
  }
  env.USE_MOCK = true
  env.MOCK_TRAINING_SCENARIO = 'empty'
  const storage = new Map()
  global.wx = {
    getStorageSync: (key) => storage.get(key),
    setStorageSync: (key, value) => storage.set(key, value),
    removeStorageSync: (key) => storage.delete(key),
    showToast() {},
    request() { assert.fail('Mock 不得发出真实请求') },
  }
  clearSession()
  await login({ phone: '13800000003', password: 'ClassFit@123' })
})
afterEach(() => { Date.now = realNow })

test('积分签到单日一次，兑换复用幂等键、扣分并发券', async () => {
  assert.equal((await read('/points/balance')).points, 680)
  assert.equal((await post('/points/sign-in')).points, 685)
  await assert.rejects(post('/points/sign-in'), { code: 1203 })
  const { records: [good, insufficient] } = await read('/points/goods')
  assert.equal(insufficient.canExchange, false)
  await assert.rejects(post('/points/exchange', { goodsId: insufficient.id }), { code: 1402 })
  const exchange = createRequest({ path: '/points/exchange', method: 'POST', data: { goodsId: good.id } })
  const result = await exchange()
  assert.deepEqual(await exchange(), result)
  assert.equal((await read('/points/balance')).points, 485)
  const wallet = await read('/coupon/my')
  assert.equal(wallet.records.find((row) => row.id === result.userCouponId).source, 2)
  assert.equal((await read('/points/records')).records[0].changePoints, -200)
})

test('训练日历和统计按同月返回，超范围月份受限', async () => {
  const month = '2026-12'
  const calendar = await read('/training/calendar', { month })
  const stats = await read('/training/stats', { month })
  assert.equal(calendar.days.length, 31)
  assert.equal(calendar.days.find((entry) => entry.date === '2026-12-06').items.length, 2)
  assert.equal(calendar.doneCount, stats.doneCount)
  assert.equal(stats.totalMinutes, stats.doneCount * 60)
  await assert.rejects(read('/training/calendar', { month: '2026-08' }), { code: 1003 })
})

test('手动计划按训练日展示，移除同步更新频次，按原契约提交', async () => {
  let definition
  let destination
  global.Page = (page) => { definition = page }
  wx.redirectTo = ({ url }) => { destination = url }
  require('../pages/member/plan-create/index')
  const page = { ...definition, data: structuredClone(definition.data), setData(patch) { Object.assign(this.data, patch) } }
  page.onLoad()
  page.onShow()
  await page.submit()
  assert.match(page.data.error, /至少一项/)
  const input = (value) => ({ detail: { value } })
  page.setName(input('每周训练'))
  page.chooseGoal({ currentTarget: { dataset: { index: 3 } } })
  page.chooseValue(input('3'))
  page.add(input(['4', '1', '2']))
  page.add(input(['1', '0', '1']))
  page.add(input(['1', '3', '0']))
  assert.deepEqual(page.data.trainingDays.map(({ day, items }) => [day, items.length]), [['第 2 天', 2], ['第 5 天', 1]])
  page.remove({ currentTarget: { dataset: { key: page.data.items[1].key } } })
  assert.equal(page.data.items.length, 2)
  await page.submit()
  const { records: [saved] } = await read('/plan/list')
  const detail = await read('/plan/' + saved.id)
  assert.equal(destination, '/pages/member/plan/index?id=' + saved.id)
  assert.equal(detail.goal, '体能')
  assert.equal(detail.weeks, 4)
  assert.deepEqual(detail.items.map(({ dayIndex, courseType, intensity }) => ({ dayIndex, courseType, intensity })), [
    { dayIndex: 2, courseType: '力量', intensity: 1 }, { dayIndex: 5, courseType: '搏击', intensity: 3 },
  ])
})

test('计划部分执行可幂等重放，放弃保留原预约及候补', async () => {
  assert.deepEqual((await read('/plan/list')).records, [])
  const result = await post('/plan', { name: '验证计划', goal: '减脂', weeks: 1,
    items: [{ dayIndex: 1, courseType: '力量' }, { dayIndex: 1, courseType: '搏击' }, { dayIndex: 1, courseType: '瑜伽' }] })
  for (const row of require('../mock/catalog').schedules) {
    const hours = row.id.endsWith('6702') ? 27 : row.id.endsWith('6706') ? 26 : 1
    row.startTime = shanghaiTime(base + hours * 3600000)
  }
  const execute = createRequest({ path: '/plan/' + result.planId + '/execute', method: 'POST', data: { autoWaitlist: true } })
  const executed = await execute()
  assert.deepEqual(executed.items.map((item) => item.result), ['BOOKED', 'WAITLIST', 'SKIPPED'])
  assert.deepEqual(await execute(), executed)
  const bookingId = executed.items[0].bookingId
  const waitlistId = executed.items[1].waitlistId
  const closed = await request({ path: '/plan/' + result.planId, method: 'DELETE' })
  assert.equal(closed.keptBookingCount, 1)
  const plan = await read('/plan/' + result.planId)
  assert.equal(plan.status, 3)
  assert.equal(plan.items[0].bookingId, bookingId)
  assert.equal(plan.items[1].waitlistId, waitlistId)
  assert.ok((await read('/booking/' + bookingId)).status < 2)
  assert.equal((await read('/waitlist/my')).records[0].id, waitlistId)
})

test('AI 草稿确认才落库，可重放且过期草稿被拒绝', async () => {
  const fixtures = require('../mock/training-drafts')
  const member = '1847362910283746305'
  const draft = fixtures.createFixture(member, base)
  assert.equal((await read('/plan/list')).total, 0)
  const confirm = createRequest({ path: '/plan', method: 'POST', data: { draftId: draft.draftId } })
  const result = await confirm()
  assert.equal(result.source, 1)
  assert.deepEqual(await confirm(), result)
  const expired = fixtures.createFixture(member, base - 31 * 60000)
  await assert.rejects(post('/plan', { draftId: expired.draftId }), { code: 1003 })
})

function planPage() {
  let definition
  global.Page = (page) => { definition = page }
  delete require.cache[require.resolve('../pages/member/plan/index')]
  require('../pages/member/plan/index')
  return { ...definition, data: structuredClone(definition.data), setData(patch) { Object.assign(this.data, patch) } }
}

test('部分结果截图预设和放弃确认文案', async () => {
  env.MOCK_TRAINING_SCENARIO = 'partial'
  const { records: [plan] } = await read('/plan/list')
  const page = planPage()
  page.onLoad({ id: plan.id })
  await page.onShow()
  assert.equal(page.data.partial, true)
  assert.equal(page.data.waiting, 1)
  page.ask({ currentTarget: { dataset: { action: 'abandon' } } })
  assert.equal(page.data.dialog.message, '已有预约和候补保留。')
})

test('训练计划全跳过后提供课表入口，重进仍能识别未匹配状态', async (t) => {
  const url = env.BASE_URL
  t.after(() => { env.BASE_URL = url })
  env.BASE_URL = 'https://classfit.invalid'
  env.USE_MOCK = false
  const planId = '1847362910283747401'
  const itemId = '1847362910283748401'
  let executed = false
  wx.request = ({ method, url, success }) => {
    assert.equal(new URL(url).pathname, '/plan/' + planId + (method === 'POST' ? '/execute' : ''))
    let data
    if (method === 'POST') {
      executed = true
      data = { planId, totalCount: 1, skippedCount: 1, waitlistCount: 0, successCount: 0, failedCount: 0,
        items: [{ itemId, result: 'SKIPPED', reason: '当天无可约场次' }] }
    } else {
      data = { status: executed ? 1 : 0,
        items: [{ id: itemId, dayIndex: 1, courseType: '瑜伽', status: executed ? 3 : 0 }] }
    }
    success({ statusCode: 200, data: { code: 0, data } })
  }
  const page = planPage()
  page.onLoad({ id: planId })
  await page.onShow()
  page.ask({ currentTarget: { dataset: { action: 'execute' } } })
  assert.equal(page.data.dialog.message, '从明天起按计划匹配课型。')
  await page.confirm()
  assert.equal(page.data.allSkipped, true)
  assert.equal(page.data.partial, false)
  assert.equal(page.data.canExecute, false)
  assert.equal(page.data.canAbandon, true)

  const reopened = planPage()
  reopened.onLoad({ id: planId })
  await reopened.onShow()
  assert.equal(reopened.data.result, null)
  assert.equal(reopened.data.badge.label, '未匹配')
  let destination
  wx.navigateTo = ({ url }) => { destination = url }
  reopened.goSchedule()
  assert.equal(destination, '/pages/member/schedule/index')
})
