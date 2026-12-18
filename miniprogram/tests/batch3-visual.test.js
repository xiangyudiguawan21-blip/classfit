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

test('课程库从约课首页接收中文关键词，提交搜索保留输入原文', async (t) => {
  const previousMock = env.USE_MOCK
  env.USE_MOCK = true
  t.after(() => { env.USE_MOCK = previousMock })
  const { pageUrl } = require('../services/transaction-page')
  const url = pageUrl('member/courses', { keyword: '燃脂搏击' })
  const encoded = url.split('keyword=')[1]
  const page = mount('courses', { keyword: encoded })
  assert.equal(page.data.keyword, '燃脂搏击')
  assert.equal(page.data.searchText, '燃脂搏击')

  const submitted = []
  page.refresh = () => submitted.push(page.data.keyword)
  page.changeKeyword({ detail: { value: '  流瑜伽  ' } })
  await page.search({ detail: { value: { keyword: encodeURIComponent('流瑜伽') } } })
  assert.equal(page.data.searchText, '流瑜伽')
  page.changeKeyword({ detail: { value: '100% 体能' } })
  await page.search({ detail: { value: '100%25%20%E4%BD%93%E8%83%BD' } })
  await page.clearSearch()
  assert.deepEqual(submitted, ['流瑜伽', '100% 体能', ''])
  assert.equal(page.data.searchText, '')
})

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
    showToast() {},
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
  assert.equal(navigation.at(-1), '/pages/member/orders/index')
  list.openOrders()
  assert.equal(navigation.at(-1), '/pages/member/orders/index')
  assert.equal(list.data.section, 2)
  const orders = mount('orders')
  await orders.onShow()
  assert.equal(orders.data.records.find((row) => row.url === pending.url)?.tone, 'warn')
  assert.ok(orders.data.records.some((row) => row.status === '已确认' && row.tone === 'good'))
  assert.ok(orders.data.records.every((row) => !row.paymentUrl))
  await orders.chooseSection({ currentTarget: { dataset: { index: 1 } } })
  assert.equal(orders.data.section, 1)
  await orders.chooseSection({ currentTarget: { dataset: { index: 2 } } })
  assert.match(orders.data.records[0].url, /\/group\/index\?id=\d{19}$/)

  const ownProfile = mount('profile-edit')
  await ownProfile.onShow()
  assert.equal(ownProfile.data.phone, '138****0003')
  await ownProfile.save()
  assert.equal(ownProfile.data.notice, '资料已保存')
  ownProfile.changeNickname({ detail: { value: ' ' } })
  await ownProfile.save()
  assert.equal(ownProfile.data.nicknameError, '请输入昵称')
  ownProfile.changeNickname({ detail: { value: '返修测试会员' } })
  ownProfile.changeGender({ detail: { value: '2' } })
  await ownProfile.save()
  await ownProfile.onShow()
  assert.equal(ownProfile.data.nickname, '返修测试会员')
  assert.equal(ownProfile.data.gender, 2)

  await register({ phone: '13800000062', password: 'ClassFit@123' })
  await list.onShow()
  assert.deepEqual(list.data.records, [])
  await choose(0)
  assert.deepEqual(list.data.records, [])
  await choose(1)
  assert.deepEqual(list.data.records, [])
  await choose(2)
  assert.deepEqual(list.data.records, [])
})

test('约课滚动区避开胶囊，开售列表按课型筛选且与上课日期去重', async () => {
  env.MOCK_TRANSACTION_SCENARIO = 'member-repair'
  // 前一个用例已装载常规目录，清除目录模块以加载本用例的截图场次。
  delete require.cache[require.resolve('../mock/catalog')]
  const { catalogResponse } = require('../mock/catalog')
  wx.getWindowInfo = () => ({ statusBarHeight: 47, windowHeight: 720 })
  wx.getMenuButtonBoundingClientRect = () => ({ bottom: 84 })
  const home = mount('booking')
  assert.equal(home.data.topInset, 84)
  assert.equal(home.data.contentHeight, 636)
  const mockGet = (url) => catalogResponse({ url, method: 'GET', response: (code, msg, data) => data })
  const { list } = mockGet('/schedule/onsale?type=1')
  assert.ok(list.length > 0)
  assert.ok(list.every((row) => row.courseType === 1))
  home.upcoming = [list[0], list[0]]
  home.tick()
  assert.equal(home.data.upcoming.length, 1)
  assert.equal(home.data.upcoming[0].startLabel, list[0].startTime.slice(5, 16))
  home.setData({ sessions: [list[0]] })
  home.tick()
  assert.deepEqual(home.data.upcoming, [])
  env.MOCK_TRANSACTION_SCENARIO = 'standard'
})

test('返修 Mock 的公开评价支持评分排序和有图筛选，且本人能看到已公开状态', async () => {
  env.MOCK_TRANSACTION_SCENARIO = 'member-repair'
  try {
    await login({ phone: '13800000003', password: 'ClassFit@123' })
    const mine = mount('reviews')
    await mine.onShow()
    assert.equal(mine.data.records[0].stateLabel, '已公开')
    mine.onLoad({ courseId: '1847362910283746601' })
    await mine.onShow()
    assert.deepEqual(mine.data.records.map((row) => row.rating), [4, 5])
    await mine.filter({ currentTarget: { dataset: { field: 'sort' } }, detail: { value: '1' } })
    assert.deepEqual(mine.data.records.map((row) => row.rating), [5, 4])
    await mine.choosePhotos({ currentTarget: { dataset: { withImage: true } } })
    assert.deepEqual(mine.data.records.map((row) => row.rating), [4])
    await mine.filter({ currentTarget: { dataset: { field: 'filter' } }, detail: { value: '5' } })
    assert.deepEqual(mine.data.records, [])
    await mine.clearFilters()
    assert.equal(mine.data.hasImage, false)
    assert.deepEqual(mine.data.records.map((row) => row.rating), [5, 4])
  } finally { env.MOCK_TRANSACTION_SCENARIO = 'standard' }
})

test('训练日历展示已有起止时间，切换到无记录月份显示空态', async () => {
  const calendar = mount('training-calendar')
  await calendar.onShow()
  assert.ok(calendar.data.items.some((item) => item.summary.startsWith('19:30–20:30')))
  await calendar.shift({ currentTarget: { dataset: { offset: 1 } } })
  const empty = calendar.data.days.find((day) => !day.hasTraining && !day.blank)
  await calendar.pick({ currentTarget: { dataset: { date: empty.date } } })
  assert.deepEqual(calendar.data.items, [])
})

test('课程助手 Mock 按问候或拉伸回答，问候不引用训练资料', async () => {
  const { start } = require('../mock/chat')
  const run = (message) => new Promise((resolve, reject) => {
    const events = []
    start('1847362910283746305', { message }, (event) => {
      events.push(event)
      if (event.type === 'done') resolve(events)
    }, reject)
  })
  const [hello, stretch] = await Promise.all([run('你好！'), run('训练后怎么拉伸？')])
  assert.match(hello.find((event) => event.type === 'answer').data.delta, /^你好/)
  assert.ok(!hello.some((event) => ['tool_call', 'tool_result', 'plan'].includes(event.type)))
  assert.match(stretch.find((event) => event.type === 'tool_result').data.result.sources[0].title, /拉伸指南/)
})
