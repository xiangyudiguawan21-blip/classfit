const env = require('../config/env')
const { request } = require('./request')

const templateKeys = ['CLASS_REMIND', 'WAITLIST_CALL', 'BOOKING_RESULT', 'REFUND_RESULT', 'SYSTEM_NOTICE']
const results = ['accept', 'reject', 'ban', 'filter']

function askWeChat(tmplIds) {
  return new Promise((resolve, reject) => {
    wx.requestSubscribeMessage({ tmplIds, success: resolve,
      fail: () => reject(new Error('微信订阅授权未完成，仍可在消息中心查看通知。')) })
  })
}

async function subscribe(templateIds, scene) {
  if (env.USE_MOCK) {
    return request({ path: '/subscribe', method: 'POST',
      data: { templateIds, scene, results: templateIds.map(() => 'accept') } })
  }
  const tmplIds = templateIds.map((key) => (env.SUBSCRIBE_TEMPLATE_IDS || {})[key])
  if (tmplIds.some((id) => typeof id !== 'string' || !id.trim()) || new Set(tmplIds).size !== tmplIds.length) {
    throw new Error('微信订阅模板尚未配置，可在消息中心查看通知。')
  }
  const reply = await askWeChat(tmplIds)
  const authorized = tmplIds.map((id) => results.includes(reply[id]) ? reply[id] : 'filter')
  return request({ path: '/subscribe', method: 'POST', data: { templateIds, scene, results: authorized } })
}

module.exports = { subscribe, templateKeys, results }
