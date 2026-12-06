const assert = require('node:assert/strict')
const { test } = require('node:test')
const env = require('../config/env')
const { login, register } = require('../services/auth')

function mount(route, options) {
  let page
  global.Page = (definition) => {
    page = { ...definition, data: structuredClone(definition.data),
      setData(data) { Object.assign(this.data, data) } }
  }
  require('../pages/member/' + route + '/index')
  page.onLoad?.(options || {})
  return page
}

test('三段记录使用原端点并保留详情、支付及候补入口，空账户三段均为空', async () => {
  env.USE_MOCK = true
  env.MOCK_RESERVATIONS_SCENARIO = 'demo'
  const storage = new Map()
  const navigation = []
  global.wx = {
    getStorageSync: (key) => storage.get(key),
    setStorageSync: (key, value) => storage.set(key, value),
    removeStorageSync: (key) => storage.delete(key),
    navigateTo: ({ url }) => navigation.push(url),
    switchTab: ({ url }) => navigation.push(url),
  }
  await login({ phone: '13800000003', password: 'ClassFit@123' })
  const list = mount('reservations')
  await list.onShow()
  const pending = list.data.records.find((row) => row.status === 0)
  assert.equal(pending.courseName, '基础瑜伽')
  assert.match(pending.url, /\/reservation\/index\?id=\d{19}$/)
  const detail = mount('reservation', { id: pending.id })
  await detail.onShow()
  detail.resumePayment()
  assert.equal(detail.data.heroLabel, '待支付')
  assert.match(navigation.at(-1), /\/payment\/index\?orderNo=P\d+$/)
  assert.ok(list.data.records.some((row) => row.status === 5))
  assert.ok(list.data.records.some((row) => row.status === 3))

  const choose = (section) => list.chooseSection({ currentTarget: { dataset: { section } } })
  await choose(1)
  assert.equal(list.data.records[0].statusLabel, '候补中')
  assert.match(list.data.records[0].url, /\/waitlist\/index\?id=\d{19}$/)
  await choose(2)
  assert.equal(list.data.records[0].statusLabel, '拼团中')
  assert.match(list.data.records[0].url, /\/group\/index\?id=\d{19}$/)

  const profile = mount('profile')
  profile.showOrders()
  await list.onShow()
  assert.equal(navigation.at(-1), '/pages/member/reservations/index')
  assert.equal(list.data.section, 0)
  assert.equal(list.data.showOrders, true)

  await register({ phone: '13800000062', password: 'ClassFit@123' })
  await list.onShow()
  assert.deepEqual(list.data.records, [])
  await choose(1)
  assert.deepEqual(list.data.records, [])
  await choose(2)
  assert.deepEqual(list.data.records, [])
})
