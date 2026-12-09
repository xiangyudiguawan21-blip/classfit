const env = require('../config/env')
const { getSession } = require('./session')
const { pageUrl } = require('./transaction-page')

const bookingStatuses = ['待支付', '已确认', '已取消', '已完成', '已爽约', '退款中', '已退款']
const paymentStatuses = ['待支付', '已支付', '已关闭', '已退款']

const waitlistStatuses = ['候补中', '待确认', '已退出', '已过期']

function waitlistStatusLabel(row) {
  return row.convertedBookingId ? '已转正' : waitlistStatuses[row.status]
}

function deadlineKey(orderNo) {
  const { userId } = getSession()
  return ['classfit.paymentExpiry', env.USE_MOCK ? 'mock' : env.BASE_URL, userId, orderNo].join(':')
}

function cacheDeadline(orderNo, expireTime) {
  if (!orderNo) return
  const key = deadlineKey(orderNo)
  if (expireTime) wx.setStorageSync(key, expireTime)
  else wx.removeStorageSync(key)
}

function quotedDeadline(orderNo) {
  return wx.getStorageSync(deadlineKey(orderNo))
}

function cardOrderKey(cardId) {
  const { userId } = getSession()
  return ['classfit.cardPayment', env.USE_MOCK ? 'mock' : env.BASE_URL, userId, cardId].join(':')
}

function cacheCardOrder(cardId, orderNo) {
  const key = cardOrderKey(cardId)
  if (orderNo) wx.setStorageSync(key, orderNo)
  else wx.removeStorageSync(key)
}

function storedCardOrder(cardId) { return wx.getStorageSync(cardOrderKey(cardId)) }

function openPayment(orderNo, freshOrder = false) {
  const url = pageUrl('member/payment', { orderNo })
  if (freshOrder) wx.redirectTo({ url })
  else wx.navigateTo({ url })
}

module.exports = { bookingStatuses, paymentStatuses, waitlistStatusLabel, cacheDeadline, quotedDeadline, openPayment, cacheCardOrder, storedCardOrder }
