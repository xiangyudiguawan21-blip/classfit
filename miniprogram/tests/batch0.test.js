const assert = require('node:assert/strict')
const { beforeEach, test } = require('node:test')
const fs = require('node:fs')
const path = require('node:path')
const env = require('../config/env')
const { createRequest, request } = require('../services/request')
const { clearSession, getSession, saveSession } = require('../services/session')
const { installAuthRecovery } = require('../services/auth')
const { syncClock, serverNow } = require('../services/clock')

const memberPath = '/pages/member/booking/index'
const coachPath = '/pages/coach/workbench/index'
const loginPath = '/pages/auth/index'
const memberId = '1847362910283746305'
const coachId = '1847362910283746302'
const password = 'ClassFit@123'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/

let currentPath
let page
let app
let navigations
let toasts
let storage

global.Page = (definition) => { page = definition }
global.App = (definition) => { app = definition }
global.getCurrentPages = () => [{ route: currentPath.slice(1) }]

beforeEach(() => {
  env.USE_MOCK = true
  env.BASE_URL = ''
  currentPath = loginPath
  storage = new Map()
  navigations = []
  toasts = []
  global.wx = {
    getStorageSync: (key) => storage.get(key),
    setStorageSync: (key, value) => storage.set(key, value),
    removeStorageSync: (key) => storage.delete(key),
    switchTab: ({ url }) => { currentPath = url; navigations.push(['tab', url]) },
    reLaunch: ({ url }) => { currentPath = url; navigations.push(['launch', url]) },
    showToast: ({ title }) => { toasts.push(title) },
    request() { assert.fail('离线模式不应发起网络请求') },
    login() { assert.fail('离线模式不应向微信获取凭证') },
  }
  clearSession()
  installAuthRecovery()
})

function mount(file) {
  const entry = require.resolve('..' + file + '.js')
  delete require.cache[entry]
  require(entry)
  return { ...page, data: { ...page.data }, setData(values) { Object.assign(this.data, values) } }
}

function form(phone, extra = {}) {
  return { detail: { value: { phone, password, ...extra } } }
}

function liveTransport(reply) {
  env.USE_MOCK = false
  env.BASE_URL = 'https://classfit.test:8080'
  const calls = []
  wx.request = (options) => {
    calls.push(options)
    reply(options, calls.length)
  }
  return calls
}

function send(options, code, data = null, msg = 'ok', statusCode = 200) {
  options.success({ statusCode, data: { code, data, msg } })
}

test('工程清单与页面文件一致，并注册四个会员 Tab', () => {
  const manifest = require('../app.json')
  const config = require('../../project.config.json')
  assert.equal(config.miniprogramRoot, 'miniprogram/')
  assert.equal('/' + manifest.pages[0], loginPath)
  assert.deepEqual(manifest.tabBar.list.map((tab) => tab.text), ['约课', '我的预约', '训练', '我的'])
  for (const tab of manifest.tabBar.list) assert.ok(manifest.pages.includes(tab.pagePath))
  for (const route of manifest.pages) {
    for (const ext of ['js', 'json', 'wxml']) {
      assert.ok(fs.existsSync(path.join(__dirname, '..', route + '.' + ext)))
    }
  }
})

test('离线会员和教练使用密码登录，路由与 19 位 ID 正确', async () => {
  const login = mount(loginPath)
  await login.submitPassword(form('13800000003'))
  assert.deepEqual(navigations.pop(), ['tab', memberPath])
  assert.equal(getSession().userId, memberId)
  assert.equal(getSession().role, 0)
  const profile = mount('/pages/member/profile/index')
  profile.onShow()
  assert.equal(profile.data.authorized, true)
  profile.signOut()
  await login.submitPassword(form('13800000002'))
  assert.deepEqual(navigations.pop(), ['launch', coachPath])
  assert.equal(getSession().userId, coachId)
  assert.equal(getSession().role, 1)
  const coach = mount(coachPath)
  coach.onShow()
  assert.equal(coach.data.authorized, true)
  profile.onShow()
  assert.equal(profile.data.authorized, false)
  assert.deepEqual(navigations.pop(), ['launch', coachPath])
})

test('离线手机号注册、重复注册、错误密码、管理员拦截和微信登录', async () => {
  const login = mount(loginPath)
  login.toggleMode()
  await login.submitPassword(form('13800000004', { code: '123456', nickname: '测试会员' }))
  assert.match(getSession().userId, /^\d{19}$/)
  assert.equal(getSession().nickname, '测试会员')
  assert.equal(currentPath, memberPath)
  clearSession()
  await login.submitPassword(form('13800000004'))
  assert.match(login.data.error, /已注册/)
  login.toggleMode()
  await login.submitPassword(form('13800000003', { password: 'Wrong123' }))
  assert.match(login.data.error, /密码错误/)
  await login.submitPassword(form('13800000001'))
  assert.deepEqual(toasts, ['请使用管理端登录入口'])
  assert.equal(getSession(), null)
  const scenario = env.MOCK_TRANSACTION_SCENARIO
  try {
    env.MOCK_TRANSACTION_SCENARIO = 'wechat-declined'
    login.chooseMethod()
    await login.submitWechat()
    assert.match(login.data.error, /微信授权未完成/)
    assert.equal(getSession(), null)
    login.choosePhone()
    assert.equal(login.data.phoneMode, true)
    assert.equal(login.data.error, '')
    env.USE_MOCK = false
    wx.login = ({ fail }) => fail({ errMsg: 'login:fail auth deny' })
    login.chooseMethod()
    await login.submitWechat()
    assert.match(login.data.error, /微信授权未完成/)
    assert.equal(getSession(), null)
  } finally {
    env.USE_MOCK = true
    env.MOCK_TRANSACTION_SCENARIO = scenario
  }
  await login.submitWechat()
  assert.equal(getSession().method, 'wechat')
  assert.equal(getSession().role, 0)
  assert.equal(currentPath, memberPath)
})

test('直连请求配置、设备 UUID 持久化、公开请求与 ID 类型检查', async () => {
  const calls = liveTransport((options, count) => {
    send(options, 0, count === 3 ? { userId: 1847362910283746305 } : { userId: memberId, records: [{ id: coachId }] })
  })
  saveSession({ token: 'real-test-token', userId: memberId, role: 0 }, 'password')
  const data = await request({ path: '/user/info', query: { venueId: coachId, search: ' 训练 ', blank: '', status: 0 } })
  assert.equal(data.records[0].id, coachId)
  assert.equal(calls[0].url, 'https://classfit.test:8080/user/info?venueId=' + coachId + '&search=%20%E8%AE%AD%E7%BB%83%20&status=0')
  assert.equal(calls[0].header.Authorization, 'Bearer real-test-token')
  assert.match(calls[0].header['X-Device-Id'], uuid)
  assert.equal(calls[0].header['X-Mock'], undefined)
  await request({ path: '/user/login', method: 'POST', auth: false, data: {} })
  assert.equal(calls[1].header['X-Device-Id'], calls[0].header['X-Device-Id'])
  assert.equal(calls[1].header.Authorization, undefined)
  assert.equal(calls[1].header['Content-Type'], 'application/json')
  await assert.rejects(request({ path: '/user/info' }), /userId 必须是字符串/)
  await assert.rejects(request({ path: '/user/info', query: { venueId: 123 } }), /venueId 必须是字符串/)
  await assert.rejects(request({ path: '/api/user/info' }), /路径格式无效/)
  assert.equal(calls.length, 3)
})

test('八种幂等写请求附加 UUID v4，普通计划和登录不附加', async () => {
  const calls = liveTransport((options) => send(options, 0))
  const paths = ['/booking', '/payment/mock-pay', '/coupon/receive',
    '/waitlist/' + memberId + '/confirm', '/group-buy', '/group-buy/' + coachId + '/join',
    '/admin/booking/' + memberId + '/refund']
  for (const path of paths) await request({ path, method: 'POST' })
  await request({ path: '/plan', method: 'POST', data: { draftId: memberId } })
  await request({ path: '/plan', method: 'POST', data: { name: '计划' } })
  await request({ path: '/user/login', method: 'POST', auth: false, data: {} })
  const keys = calls.map((entry) => entry.header['Idempotency-Key'])
  keys.slice(0, 8).forEach((key) => assert.match(key, uuid))
  assert.equal(new Set(keys.slice(0, 8)).size, 8)
  assert.deepEqual(keys.slice(8), [undefined, undefined])
})

test('一次提交的自动和手动超时重试沿用原键及原请求体', async () => {
  const calls = liveTransport((options, count) => {
    if (count <= 2) options.fail({ errMsg: 'request:fail timeout' })
    else send(options, 0)
  })
  const data = { scheduleId: memberId }
  const execute = createRequest({ path: '/booking', method: 'POST', data })
  const pending = execute()
  assert.strictEqual(execute(), pending)
  await assert.rejects(pending, /请求超时/)
  data.scheduleId = coachId
  await execute()
  await createRequest({ path: '/booking', method: 'POST', data })()
  const keyAt = (index) => calls[index].header['Idempotency-Key']
  assert.match(keyAt(0), uuid)
  assert.equal(keyAt(0), keyAt(1))
  assert.equal(keyAt(0), keyAt(2))
  assert.notEqual(keyAt(0), keyAt(3))
  assert.deepEqual(calls.map((entry) => entry.data.scheduleId), [memberId, memberId, memberId, coachId])
})

test('HTTP 200 的 1001 清除密码会话，1002 拦截并提示，HTTP 401 不触发重登', async () => {
  const calls = liveTransport((options, count) => {
    if (count === 1) send(options, 1002, null, '无权访问')
    if (count === 2) send(options, 1001, null, '未登录', 401)
    if (count === 3) send(options, 1001, null, '未登录')
  })
  currentPath = memberPath
  saveSession({ token: 'old', userId: memberId, role: 0 }, 'password')
  await assert.rejects(request({ path: '/user/info' }), { code: 1002 })
  assert.deepEqual(toasts, ['无权访问'])
  assert.equal(currentPath, memberPath)
  await assert.rejects(request({ path: '/user/info' }), /服务返回异常/)
  assert.equal(getSession().token, 'old')
  await assert.rejects(request({ path: '/user/info' }), { code: 1001 })
  assert.deepEqual(navigations, [['launch', loginPath]])
  assert.equal(getSession(), null)
  assert.equal(calls.length, 3)
})

test('微信会话并发过期只静默换取一次，幂等写重放仍用原键', async () => {
  const calls = liveTransport((options) => {
    if (options.url.endsWith('/user/wxLogin')) {
      send(options, 0, { token: 'new', userId: memberId, role: 0 })
    } else if (options.header.Authorization === 'Bearer old') {
      send(options, 1001, null, '未登录')
    } else {
      send(options, 0, { id: coachId })
    }
  })
  let logins = 0
  wx.login = ({ success }) => { logins++; success({ code: 'fresh-wechat-code' }) }
  saveSession({ token: 'old', userId: memberId, role: 0 }, 'wechat')
  await Promise.all([
    request({ path: '/booking', method: 'POST', data: { scheduleId: coachId } }),
    request({ path: '/user/info' }),
  ])
  assert.equal(logins, 1)
  assert.equal(getSession().token, 'new')
  const writes = calls.filter(({ url }) => url.endsWith('/booking'))
  assert.equal(writes.length, 2)
  assert.equal(writes[0].header['Idempotency-Key'], writes[1].header['Idempotency-Key'])
  assert.equal(calls.find(({ url }) => url.endsWith('/user/wxLogin')).data.code, 'fresh-wechat-code')
})

test('静默微信登录返回其他用户时要求重登', async () => {
  const calls = liveTransport((options) => {
    if (options.url.endsWith('/user/wxLogin')) send(options, 0, { token: 'new', userId: coachId, role: 1 })
    else send(options, 1001)
  })
  wx.login = ({ success }) => success({ code: 'fresh-wechat-code' })
  currentPath = memberPath
  saveSession({ token: 'old', userId: memberId, role: 0 }, 'wechat')
  await assert.rejects(request({ path: '/user/info' }), { code: 1001 })
  assert.equal(getSession(), null)
  assert.equal(currentPath, loginPath)
  assert.equal(calls.length, 2)
})

test('Mock 校准返回毫秒级偏移，前台每 30 秒校准，后台暂停', async (context) => {
  assert.ok(Math.abs(await syncClock()) < 2000)
  assert.ok(Math.abs(serverNow() - Date.now()) < 2000)
  const calls = liveTransport((options) => send(options, 0, { timestamp: Date.now() + 120000 }))
  context.mock.method(global, 'setInterval', (handler, delay) => {
    assert.equal(delay, 30000)
    interval = handler
    return 42
  })
  context.mock.method(global, 'clearInterval', (timer) => {
    assert.equal(timer, 42)
    interval = null
  })
  let interval
  require('../app')
  app.onLaunch()
  app.onShow()
  app.onShow()
  await syncClock()
  assert.equal(calls.length, 1)
  assert.ok(Math.abs(serverNow() - Date.now() - 120000) < 2000)
  assert.equal(calls[0].url, 'https://classfit.test:8080/common/time')
  await interval()
  assert.equal(calls.length, 2)
  app.onHide()
  assert.equal(interval, null)
})
