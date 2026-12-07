const env = require('../config/env')
const { getSession } = require('./session')
const { pageUrl } = require('./transaction-page')

const bookingStatuses = ['待支付', '已确认', '已取消', '已完成', '已爽约', '退款中', '已退款']
const paymentStatuses = ['待支付', '已支付', '已关闭', '已退款']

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

let orderListOwner

function openBookingOrders() {
  orderListOwner = getSession()?.userId
  wx.switchTab({ url: '/pages/member/reservations/index', fail() { orderListOwner = undefined } })
}

function takeBookingOrders() {
  const requested = Boolean(orderListOwner && orderListOwner === getSession()?.userId)
  orderListOwner = undefined
  return requested
}

let couponIntent

function openBookingWithCoupon(id) {
  const owner = getSession()
  if (!owner) return
  const intent = { owner, id }
  couponIntent = intent
  wx.switchTab({ url: '/pages/member/booking/index', fail() {
    if (couponIntent === intent) couponIntent = undefined
  } })
}

function takeBookingCoupon() {
  const intent = couponIntent
  couponIntent = undefined
  return intent?.owner === getSession() ? intent?.id : undefined
}

module.exports = { openBookingWithCoupon, takeBookingCoupon, openBookingOrders, takeBookingOrders, bookingStatuses, paymentStatuses, cacheDeadline, quotedDeadline, openPayment, cacheCardOrder, storedCardOrder }
