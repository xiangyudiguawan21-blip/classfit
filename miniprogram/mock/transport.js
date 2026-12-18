const { uuidV4 } = require('../services/uuid')
const { catalogResponse } = require('./catalog')
const { bookingResponse } = require('./booking')
const { paymentSubstitute } = require('./payment-substitute')
const { reservationsResponse, seedReservationVisuals } = require('./reservations')
const { coachResponse } = require('./coach')

const DEMO_PASSWORD = 'ClassFit@123'
const accounts = new Map([
  ['13800000003', { userId: '1847362910283746305', role: 0, nickname: '演示会员', password: DEMO_PASSWORD }],
  ['13800000002', { userId: '1847362910283746302', role: 1, nickname: '演示教练', password: DEMO_PASSWORD }],
  ['13800000001', { userId: '1847362910283746301', role: 2, password: DEMO_PASSWORD }],
])
const wechatMember = { userId: '1847362910283746306', role: 0, nickname: '微信会员' }
let nextAccount = 1000
const usedWechatCodes = new Set()
const identities = new Map()

function response(code, msg, data = null) {
  return { statusCode: 200, data: { code, msg, data } }
}

function loginSuccess({ userId, nickname, role }, extra) {
  const token = 'mock-' + uuidV4()
  const identity = { userId, nickname, role }
  wx.setStorageSync('classfit.mock.identity', { token, ...identity })
  identities.set('Bearer ' + token, identity)
  return response(0, 'ok', { ...identity, token, ...extra })
}

function respond({ url, method, data = {}, header }) {
  if (method === 'GET' && url === '/common/time') {
    const timestamp = Date.now()
    const serverTime = new Date(timestamp + 8 * 60 * 60 * 1000).toISOString().slice(0, 19).replace('T', ' ')
    return response(0, 'ok', { timestamp, serverTime, timezone: 'Asia/Shanghai', offsetSeconds: 0 })
  }
  if (method === 'POST' && url === '/user/login') {
    const account = accounts.get(data.phone)
    if (!account || account.password !== data.password) return response(1003, '手机号或密码错误')
    if (account.role === 2) return response(1002, '请使用管理端登录入口')
    return loginSuccess(account, { avatarUrl: '', isNewUser: false })
  }
  if (method === 'POST' && url === '/user/register') {
    if (!/^1[3-9]\d{9}$/.test(data.phone)) return response(1003, '手机号格式不正确')
    if (!/^(?=.*[a-z])(?=.*\d).{6,32}$/i.test(data.password)) return response(1003, '密码需 6~32 位且包含字母与数字')
    if (data.nickname && data.nickname.length > 50) return response(1003, '昵称最多 50 字')
    if (data.code && data.code !== '123456') return response(1003, '验证码不正确')
    if (accounts.has(data.phone)) return response(1003, '该手机号已注册，请直接登录')
    const account = {
      userId: '184736291028374' + String(nextAccount++),
      role: 0,
      nickname: data.nickname || '会员' + data.phone.slice(-4),
      password: data.password,
    }
    accounts.set(data.phone, account)
    return loginSuccess(account)
  }
  if (method === 'POST' && url === '/user/wxLogin') {
    if (typeof data.code !== 'string' || !data.code.startsWith('mock-') || usedWechatCodes.has(data.code)) {
      return response(1003, '登录凭证无效，请重新授权')
    }
    const isNewUser = usedWechatCodes.size === 0
    usedWechatCodes.add(data.code)
    return loginSuccess(wechatMember, { isNewUser, needBindPhone: true, avatarUrl: '', coachId: null })
  }
  require('./groups').sweep(Date.now())
  const catalog = catalogResponse({ url, method, response })
  if (catalog) return catalog
  const saved = wx.getStorageSync('classfit.mock.identity')
  const owner = identities.get(header.Authorization) ||
    (saved && header.Authorization === 'Bearer ' + saved.token ? saved : null)
  if (method === 'GET' && url.split('?')[0] === '/review/list') {
    const query = require('./booking').decodeQuery(url.split('?')[1] || '')
    return require('./reviews').reviewsResponse({ path: '/review/list', method, query, owner, response,
      ok: (result) => response(0, 'ok', result) })
  }
  if (!owner) return response(1001, '请先登录')
  if (url === '/user/info' && ['GET', 'PUT'].includes(method)) {
    const key = 'classfit.mock.profile:' + owner.userId
    const profile = { id: owner.userId, role: owner.role, nickname: owner.nickname || '',
      phone: [...accounts].find(([, account]) => account.userId === owner.userId)?.[0] || null,
      avatarUrl: '', gender: 0, ...wx.getStorageSync(key) }
    if (method === 'GET') return response(0, 'ok', profile)
    const { nickname, gender } = data
    if (require('../config/env').MOCK_TRANSACTION_SCENARIO === 'member-repair' && nickname === '模拟保存失败') {
      return response(1003, '该昵称不可用，请更换昵称后重试')
    }
    if (nickname !== undefined && (typeof nickname !== 'string' || !nickname.trim() || nickname.length > 50)) {
      return response(1003, '昵称须为 1 至 50 个字符')
    }
    if (gender !== undefined && ![0, 1, 2].includes(gender)) return response(1003, '性别选项无效')
    wx.setStorageSync(key, { nickname: nickname ?? profile.nickname, gender: gender ?? profile.gender })
    return response(0, 'ok')
  }
  const context = { url, method, response, data, header, owner }
  seedReservationVisuals({ ...context, now: Date.now(), query: {}, ok: (result) => response(0, 'ok', result) })
  const booking = bookingResponse(context) || paymentSubstitute(context) || reservationsResponse(context) || coachResponse(context)
  if (booking) return booking
  const [path, search = ''] = url.split('?')
  const query = require('./booking').decodeQuery(search)
  const scoped = { ...context, path, query, now: Date.now(), ok: (result) => response(0, 'ok', result) }
  const courses = require('./coach-courses').coachCourses(scoped)
  if (courses) return courses
  const batch2 = require('./waitlist').waitlistResponse(scoped) || require('./notifications').notificationsResponse(scoped) ||
    require('./assets').assetResponse(scoped) || require('./reviews').reviewsResponse(scoped) || require('./groups').groupsResponse(scoped)
  if (batch2) return batch2
  return require('./points').pointsResponse(scoped) || require('./training').trainingResponse(scoped) ||
    require('./chat').chatResponse(scoped) || response(1500, '此接口暂无离线模拟')
}

module.exports = { respond }
