const env = require('../config/env')
const { getSession } = require('./session')
const { uuidV4 } = require('./uuid')

const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i
const idField = /^(?:id|ids|checkinBy|.*Ids?)$/
const idempotentWrites = [
  /^\/booking$/,
  /^\/payment\/mock-pay$/,
  /^\/points\/exchange$/,
  /^\/plan\/[^/]+\/execute$/,
  /^\/coupon\/receive$/,
  /^\/card\/purchase$/,
  /^\/waitlist\/[^/]+\/confirm$/,
  /^\/group-buy$/,
  /^\/group-buy\/[^/]+\/join$/,
  /^\/admin\/booking\/[^/]+\/refund$/,
]

let recoverUnauthorized = async () => null
let rejectUnauthorized = () => {}

function setUnauthorizedHandlers(recover, reject) {
  recoverUnauthorized = recover
  rejectUnauthorized = reject
}

function checkIdTypes(value, key = '') {
  if (Array.isArray(value)) {
    value.forEach((item) => checkIdTypes(item, key))
  } else if (value !== null && typeof value === 'object' && !idField.test(key)) {
    Object.keys(value).forEach((field) => checkIdTypes(value[field], field))
  } else if (value != null && idField.test(key) && typeof value !== 'string') {
    throw new Error(key + ' 必须是字符串')
  }
}

function getDeviceId() {
  const storageKey = 'classfit.deviceId'
  const existing = wx.getStorageSync(storageKey)
  if (typeof existing === 'string' && uuidPattern.test(existing)) return existing
  const deviceId = uuidV4()
  wx.setStorageSync(storageKey, deviceId)
  return deviceId
}

function querySuffix(query) {
  if (!query) return ''
  checkIdTypes(query)
  const pairs = Object.keys(query)
    .filter((key) => query[key] != null && query[key] !== '')
    .map((key) => encodeURIComponent(key) + '=' + encodeURIComponent(query[key]))
  return pairs.length ? '?' + pairs.join('&') : ''
}

function send(options) {
  if (env.USE_MOCK) {
    return Promise.resolve().then(() => require('../mock/transport').respond(options))
  }
  const baseUrl = env.BASE_URL.replace(/\/+$/, '')
  if (!/^https?:\/\/[^/\s?#]+$/.test(baseUrl)) {
    return Promise.reject(new Error('请在 env.js 配置后端地址'))
  }
  return new Promise((resolve, reject) => {
    wx.request({
      ...options,
      url: baseUrl + options.url,
      timeout: 10000,
      success: resolve,
      fail(error) {
        const timeout = /timeout/i.test(error.errMsg || '')
        reject(Object.assign(new Error(timeout ? '请求超时，请重试' : '无法连接服务，请检查网络'), { timeout }))
      },
    })
  })
}

// 每次用户发起操作创建一次；手动重试调用同一个 execute。
function createRequest({ path, method = 'GET', data, query, auth = true, canSend }) {
  method = method.toUpperCase()
  if (!/^\/(?!\/|api(?:\/|$))[^?#]*$/.test(path)) throw new Error('请求路径格式无效')
  if (method === 'GET' && data !== undefined) throw new Error('GET 参数应放在 query')
  checkIdTypes(data)
  const payload = data === undefined ? undefined : JSON.parse(JSON.stringify(data))
  const url = path + querySuffix(query)
  const requiresKey = method === 'POST' && (idempotentWrites.some((pattern) => pattern.test(path)) ||
    (path === '/plan' && payload && payload.draftId != null))
  const key = requiresKey ? uuidV4() : null
  let ownerId
  let inFlight

  async function run(session, canRecover, canRetryTimeout) {
    if (canSend && !canSend()) throw new Error('当前无法提交，请刷新后确认状态')
    const header = { 'X-Device-Id': getDeviceId() }
    if (payload !== undefined) header['Content-Type'] = 'application/json'
    if (session) header.Authorization = 'Bearer ' + session.token
    if (key) header['Idempotency-Key'] = key
    if (env.USE_MOCK) header['X-Mock'] = '1'

    let response
    try {
      response = await send({ url, method, data: payload, header })
    } catch (error) {
      if (key && canRetryTimeout && error.timeout && (!auth || getSession() === session)) {
        return run(session, canRecover, false)
      }
      throw error
    }

    const body = response.data
    if (response.statusCode !== 200 || !body || !Number.isInteger(body.code)) {
      throw new Error('服务返回异常，请稍后重试')
    }
    if (body.code === 0) {
      checkIdTypes(body.data)
      return body.data
    }
    if (body.code === 1001 && auth) {
      if (canRecover) {
        const recovered = await recoverUnauthorized(session)
        if (recovered) return run(recovered, false, canRetryTimeout)
      } else {
        rejectUnauthorized(session)
      }
    }
    if (body.code === 1002) {
      wx.showToast({ title: body.msg || '无权限执行此操作', icon: 'none' })
    }
    throw Object.assign(new Error(body.msg || '请求失败，请稍后重试'), { code: body.code })
  }

  return function execute() {
    const session = auth ? getSession() : null
    const currentOwner = session ? session.userId : null
    if (key && ownerId !== undefined && ownerId !== currentOwner) {
      return Promise.reject(new Error('登录账号已变更，请重新发起操作'))
    }
    ownerId = currentOwner
    if (!inFlight) {
      inFlight = run(session, true, true).finally(() => { inFlight = null })
    }
    return inFlight
  }
}

async function request(options) {
  return createRequest(options)()
}

async function recoverStreamSession(session) {
  const recovered = await recoverUnauthorized(session)
  return recovered?.userId === session.userId
}

module.exports = { createRequest, request, setUnauthorizedHandlers, getDeviceId, recoverStreamSession }
