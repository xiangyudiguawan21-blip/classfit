const env = require('../config/env')
const { serverNow } = require('./clock')
const { timestamp, validDeadline } = require('./transaction-time')

function storageKey(userId) {
  const endpoint = env.USE_MOCK ? 'mock' : 'remote:' + env.BASE_URL.replace(/\/+$/, '')
  return 'classfit.chatDrafts:' + endpoint + ':' + userId
}

function active(draft) {
  return typeof draft?.draftId === 'string' && Array.isArray(draft.items) &&
    serverNow() < timestamp(validDeadline(draft.expireAt))
}

function entries(userId) {
  const rows = wx.getStorageSync(storageKey(userId))
  return Array.isArray(rows) ? rows : []
}

function update(userId, rows) {
  const key = storageKey(userId)
  if (rows.length) wx.setStorageSync(key, rows)
  else wx.removeStorageSync(key)
}

function readDraft(userId, sessionId) {
  if (!userId || !sessionId) return null
  const rows = entries(userId)
  const valid = rows.filter((row) => active(row.draft))
  if (valid.length !== rows.length) update(userId, valid)
  return valid.find((row) => row.sessionId === sessionId)?.draft || null
}

function saveDraft(userId, sessionId, draft) {
  if (!userId || !sessionId || !active(draft)) return
  const rows = entries(userId).filter((row) => row.sessionId !== sessionId && active(row.draft))
  update(userId, rows.concat({ sessionId, draft }))
}

function removeDraft(userId, sessionId, draftId) {
  if (!userId || !sessionId) return
  const rows = entries(userId)
  const remaining = rows.filter((row) => row.sessionId !== sessionId || (draftId && row.draft.draftId !== draftId))
  if (rows.length !== remaining.length) update(userId, remaining)
}

module.exports = { readDraft, saveDraft, removeDraft }
