const env = require('../config/env')

function storageKey() {
  return env.USE_MOCK ? 'classfit.session.mock' : 'classfit.session.' + env.BASE_URL
}

let session

function validIdentity(value) {
  return Boolean(value && typeof value.token === 'string' && value.token &&
    typeof value.userId === 'string' && /^\d+$/.test(value.userId) &&
    (value.role === 0 || value.role === 1))
}

function getSession() {
  if (session === undefined) {
    const saved = wx.getStorageSync(storageKey())
    session = validIdentity(saved) ? saved : null
  }
  return session
}

function saveSession(data, method) {
  if (!validIdentity(data)) throw new Error('登录响应中的用户 ID、角色或令牌无效')
  const next = {
    token: data.token,
    userId: data.userId,
    role: data.role,
    nickname: data.nickname || '',
    method,
  }
  wx.setStorageSync(storageKey(), next)
  session = next
  return next
}

function clearSession() {
  session = null
  wx.removeStorageSync(storageKey())
}

module.exports = { getSession, saveSession, clearSession }
