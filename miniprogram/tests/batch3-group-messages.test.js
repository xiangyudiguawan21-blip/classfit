const assert = require('node:assert/strict')
const { test } = require('node:test')
const env = require('../config/env')
const { login, register } = require('../services/auth')
const { request } = require('../services/request')
const { pageUrl } = require('../services/transaction-page')

function mount(route, options = {}) {
  let page
  global.Page = (definition) => {
    page = { ...definition, data: structuredClone(definition.data),
      setData(update) {
        for (const [key, value] of Object.entries(update)) {
          const cell = /^records\[(\d+)\]\.(\w+)$/.exec(key)
          if (cell) this.data.records[cell[1]][cell[2]] = value
          else this.data[key] = value
        }
      },
    }
  }
  const path = '../pages/member/' + route + '/index'
  delete require.cache[require.resolve(path)]
  require(path)
  page.onLoad?.(options)
  return page
}

const tap = (dataset) => ({ currentTarget: { dataset } })

test('第三轮 Mock 从场次发现到本人拼团状态及原预约，消息直达与失效回退', async (t) => {
  const original = { ...env }
  Object.assign(env, { USE_MOCK: true, MOCK_RESERVATIONS_SCENARIO: 'standard', MOCK_TRANSACTION_SCENARIO: 'group-messages' })
  t.after(() => Object.assign(env, original))
  const storage = new Map()
  const navigation = []
  const boxing = '1847362910283746701'
  const strength = '1847362910283746702'
  global.wx = {
    getStorageSync: (key) => storage.get(key),
    setStorageSync: (key, value) => storage.set(key, value),
    setNavigationBarTitle: ({ title }) => navigation.push(title),
    navigateTo: ({ url }) => navigation.push(url),
    navigateBack: () => navigation.push('back'),
    redirectTo: ({ url }) => navigation.push(url),
    removeTabBarBadge: ({ index }) => navigation.push('clear:' + index),
  }
  global.getCurrentPages = () => [{ route: 'pages/member/session/index', scheduleId: boxing }, {}]
  await login({ phone: '13800000003', password: 'ClassFit@123' })

  const discovery = mount('groups', { scheduleId: boxing })
  t.after(() => discovery.onHide())
  await discovery.onShow()
  assert.equal(navigation.at(-1), '拼团发现')
  assert.equal(discovery.data.schedule.courseName, '燃脂搏击')
  assert.match(discovery.data.records[0].progress, /已支付 1 \/ 2 人/)
  assert.equal(discovery.data.records[0].available, true)
  discovery.backToSchedule()
  assert.equal(navigation.at(-1), 'back')

  const empty = mount('groups', { scheduleId: strength })
  t.after(() => empty.onHide())
  await empty.onShow()
  assert.deepEqual(empty.data.records, [])
  empty.backToSchedule()
  assert.equal(navigation.at(-1), pageUrl('member/session', { id: strength }))

  const own = mount('groups')
  await own.onShow()
  assert.equal(navigation.at(-1), '我的拼团')
  assert.deepEqual(own.data.records.map(({ status }) => status), [0, 1, 2])
  const [pending, formed, expired] = own.data.records
  const pendingPage = mount('group', { id: pending.groupBuyId })
  await pendingPage.refresh()
  assert.equal(pendingPage.data.canPay, true)
  assert.ok(pendingPage.data.activity && pendingPage.data.personal)
  assert.notEqual(pendingPage.data.activity, pendingPage.data.personal)
  pendingPage.pay()
  assert.match(navigation.at(-1), /payment\/index\?orderNo=P/)
  await request({ path: '/payment/mock-pay', method: 'POST', data: { orderNo: pendingPage.data.mine.paymentOrderNo } })
  await pendingPage.refresh()
  assert.equal(pendingPage.data.members.find((member) => member.self)?.label, '已支付')
  assert.equal(pendingPage.data.personal, '')
  assert.ok(pendingPage.data.activity)
  assert.equal(pendingPage.data.group.paidCount, 1)
  assert.equal(pendingPage.data.canPay, false)

  const formedPage = mount('group', { id: formed.groupBuyId })
  await formedPage.refresh()
  const bookingId = formedPage.data.mine.bookingId
  assert.match(bookingId, /^\d{19}$/)
  assert.equal((await request({ path: '/booking/' + bookingId })).status, 1)

  const expiredPage = mount('group', { id: expired.groupBuyId })
  await expiredPage.refresh()
  assert.equal(expiredPage.data.members.find((member) => member.self)?.label, '已退款')
  assert.equal(expiredPage.data.canPay, false)
  assert.equal((await request({ path: '/payment/' + expiredPage.data.mine.paymentOrderNo })).status, 3)

  const messages = mount('messages')
  await messages.onShow()
  assert.ok(messages.data.records.some(({ isRead }) => isRead))
  assert.ok(messages.data.records.some(({ isRead }) => !isRead))
  await messages.chooseCategory(tap({ index: 2 }))
  assert.ok(messages.data.records.every(({ type }) => type === 4))
  await messages.chooseCategory(tap({ index: 1 }))
  const valid = messages.data.records.find(({ bizType }) => bizType === 'booking')
  assert.ok(valid)
  await messages.openRelated(tap({ id: valid.id }))
  assert.equal(navigation.at(-1), pageUrl('member/reservation', { id: valid.bizId }))
  const unavailable = messages.data.records.find(({ bizType }) => bizType === 'waitlist')
  await messages.openRelated(tap({ id: unavailable.id }))
  assert.match(messages.data.targetError, /已不可查看/)
  assert.equal(navigation.at(-1), pageUrl('member/reservation', { id: valid.bizId }))
  env.MOCK_TRANSACTION_SCENARIO = 'visual'
  const { records: waitlist } = await request({ path: '/waitlist/my' })
  env.MOCK_TRANSACTION_SCENARIO = 'group-messages'
  const { getSession } = require('../services/session')
  require('../mock/notifications').notify(getSession().userId, 2, '候补状态更新', '基础瑜伽', 'waitlist', waitlist[0].id)
  await messages.refresh()
  const availableWaitlist = messages.data.records.find(({ bizId }) => bizId === waitlist[0].id)
  await messages.openRelated(tap({ id: availableWaitlist.id }))
  assert.equal(navigation.at(-1), pageUrl('member/waitlist', { id: waitlist[0].id }))
  await messages.markAll()
  assert.equal(messages.data.total, 0)
  await messages.chooseCategory(tap({ index: 0 }))
  assert.ok(messages.data.records.length)
  assert.ok(messages.data.records.every(({ isRead }) => isRead))
  messages.toggleSettings()
  assert.equal(messages.data.settings, true)

  await register({ phone: '13800000081', password: 'ClassFit@123' })
  const emptyInbox = mount('messages')
  await emptyInbox.onShow()
  assert.deepEqual(emptyInbox.data.records, [])
})
