const env = require('../config/env')
const { request, setUnauthorizedHandlers } = require('./request')
const { getSession, saveSession, clearSession } = require('./session')
const { showLogin } = require('./navigation')
const { uuidV4 } = require('./uuid')

function register(data) {
  return submitAuth('/user/register', data, 'password')
}

function login(data) {
  return submitAuth('/user/login', data, 'password')
}

async function submitAuth(path, data, method) {
  const result = await request({ path, method: 'POST', data, auth: false })
  return saveSession(result, method)
}

function getWechatCode() {
  if (env.USE_MOCK) {
    return env.MOCK_TRANSACTION_SCENARIO === 'wechat-declined'
      ? Promise.reject(new Error('微信授权未完成，可使用手机号登录。'))
      : Promise.resolve('mock-' + uuidV4())
  }
  return new Promise((resolve, reject) => {
    wx.login({
      success(result) {
        if (result.code) resolve(result.code)
        else reject(new Error('未能获取微信登录凭证，请重试'))
      },
      fail(result) {
        const declined = /cancel|deny|denied|reject/i.test(result?.errMsg || '')
        reject(new Error(declined ? '微信授权未完成，可使用手机号登录。' : '微信登录暂不可用，请重试'))
      },
    })
  })
}

async function exchangeWechatCode() {
  const code = await getWechatCode()
  return request({ path: '/user/wxLogin', method: 'POST', data: { code }, auth: false })
}

async function loginWithWechat() {
  return saveSession(await exchangeWechatCode(), 'wechat')
}

function endExpiredSession(expired) {
  if (getSession() !== expired) return
  if (expired) clearSession()
  showLogin()
}

function installAuthRecovery() {
  const recoveries = new WeakMap()
  async function recoverOnce(expired) {
    try {
      const result = await exchangeWechatCode()
      if (getSession() !== expired) return null
      if (result.userId === expired.userId && result.role === expired.role) {
        return saveSession(result, 'wechat')
      }
    } catch {
      // 由登录页继续认证。
    }
    endExpiredSession(expired)
    return null
  }

  setUnauthorizedHandlers(async (expired) => {
    if (!expired || expired.method !== 'wechat') {
      endExpiredSession(expired)
      return null
    }
    if (recoveries.has(expired)) {
      const recovered = await recoveries.get(expired)
      return recovered && getSession() === recovered ? recovered : null
    }
    if (getSession() !== expired) return null
    const recovery = recoverOnce(expired)
    recoveries.set(expired, recovery)
    return recovery
  }, endExpiredSession)
}

module.exports = { register, login, loginWithWechat, installAuthRecovery }
