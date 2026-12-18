const env = require('../config/env')
const { schedules, paginate } = require('./catalog')
const { timestamp, shanghaiTime } = require('../services/transaction-time')

const demoMember = '1847362910283746305'
const demoCard = '1847362910283747101'
const cards = new Map()
const cardOrders = new Map()
const coupons = []
const deductions = []
const writes = new Map()
const day = 86400000
let serial = 0
const id = () => '1847362910288' + String(++serial).padStart(6, '0')
const matches = (value, filter) => !filter || filter.split(',').includes(String(value))
const templates = [
  { id: '1847362910283746901', name: '满 39 减 10', type: 1, thresholdAmount: 39, discountAmount: 10 },
  { id: '1847362910283746902', name: '满 99 享 9 折', type: 2, thresholdAmount: 99, discountRatio: 0.9 },
].map((row) => ({ ...row, validDays: 7, perUserLimit: 2, remainStock: 20, endTime: shanghaiTime(Date.now() + 30 * day) }))

function memberCards(owner, now) {
  if (owner.userId === demoMember && env.MOCK_TRANSACTION_SCENARIO !== 'assets-empty' && !cards.has(demoCard)) {
    cards.set(demoCard, { id: demoCard, userId: demoMember, name: '10 次搏击卡', status: 1, type: 1,
      totalCredits: 10, usedCredits: 0, price: 399, validFrom: shanghaiTime(now), validUntil: null, version: 0 })
  }
  const mine = [...cards.values()].reverse().filter((card) => card.userId === owner.userId)
  for (const card of mine) {
    if (card.status === 1 && card.validUntil && now > timestamp(card.validUntil)) card.status = 3
  }
  return mine
}

function cardView({ userId, ...card }, now) {
  const entry = card.status === 0 && [...cardOrders.entries()].find(([, order]) =>
    order.card.id === card.id && order.userId === userId && order.payment.status === 0 && now < timestamp(order.payExpireTime))
  return { ...card, remainCredits: card.totalCredits ? card.totalCredits - card.usedCredits : null,
    paymentOrderNo: entry ? entry[0] : null, payExpireTime: entry ? entry[1].payExpireTime : null }
}

function couponView({ userId, ...coupon }, now) {
  return { ...coupon, status: coupon.status === 0 && now > timestamp(coupon.expiredAt) ? 2 : coupon.status }
}

function bookingCard(owner, row, cardId, now) {
  return memberCards(owner, now).find((card) => card.id === cardId && card.status === 1 &&
    (!card.validUntil || now <= timestamp(card.validUntil)) && (!card.totalCredits || card.usedCredits < card.totalCredits) &&
    (cardId !== demoCard || row.courseType === 2))
}

function quoteCoupon(owner, coupon, amount, cardId, now) {
  const userCouponId = coupon.id
  const { name, type, thresholdAmount } = coupon
  const reason = coupon.userId !== owner.userId || couponView(coupon, now).status !== 0 ? '优惠券已过期或已使用' :
    amount < thresholdAmount ? '未达门槛 ' + thresholdAmount + ' 元' :
      (type === 3 ? !cardId : Boolean(cardId)) ? '不适用于此结算方式' : ''
  if (reason) return { userCouponId, name, type, reason, code: 1401 }
  const money = (value) => Math.round(value * 100) / 100
  const discountAmount = money(Math.min(amount, type === 2 ? amount * (1 - coupon.discountRatio) : coupon.discountAmount))
  return { userCouponId, name, type, discountAmount, payAmount: money(amount - discountAmount) }
}

function bookingCoupon(owner, couponId, amount, cardId, now) {
  const coupon = coupons.find((item) => item.id === couponId && item.userId === owner.userId)
  return coupon && quoteCoupon(owner, coupon, amount, cardId, now)
}

function recordDeduction(card, type, credits, bookingId, amount, remark, now) {
  deductions.unshift({ id: id(), cardId: card.id, bookingId, type, credits, amount,
    balanceCredits: cardView(card).remainCredits, remark, createTime: shanghaiTime(now) })
}

function useAssets(booking, now) {
  const card = cards.get(booking.cardId)
  if (card && booking.deductCredits) {
    card.usedCredits += booking.deductCredits
    if (card.usedCredits === card.totalCredits) card.status = 2
    card.version += 1
    recordDeduction(card, 1, -booking.deductCredits, booking.id, 0, '预约' + booking.schedule.courseName + '扣次', now)
  }
  const coupon = coupons.find((item) => item.id === booking.userCouponId)
  if (coupon) Object.assign(coupon, { status: 1, usedBookingId: booking.id })
}

function returnAssets(booking, refundCredits, now) {
  const card = cards.get(booking.cardId)
  if (card && refundCredits) {
    card.usedCredits -= refundCredits
    if (card.status === 2) card.status = 1
    card.version += 1
    recordDeduction(card, 2, refundCredits, booking.id, 0, '取消预约退次', now)
  }
  const coupon = coupons.find((item) => item.id === booking.userCouponId && item.usedBookingId === booking.id)
  if (!coupon || now > timestamp(coupon.expiredAt)) return false
  Object.assign(coupon, { status: 0, usedBookingId: null })
  return true
}

function issuePointsCoupon(owner, couponId, now) {
  const template = templates.find((row) => row.id === couponId)
  if (!template || !template.remainStock || now > timestamp(template.endTime)) return null
  const { id: templateId, name, type, thresholdAmount, discountAmount, discountRatio, validDays } = template
  const coupon = { id: id(), userId: owner.userId, couponId: templateId, name, type, thresholdAmount, discountAmount, discountRatio,
    source: 2, status: 0, validFrom: shanghaiTime(now), expiredAt: shanghaiTime(now + validDays * day),
    receivedAt: shanghaiTime(now), usedBookingId: null }
  coupons.push(coupon)
  template.remainStock -= 1
  return coupon
}

function activateCard(order, now) {
  const card = order.card
  const end = new Date(now + 8 * 3600000)
  const dayOfMonth = end.getUTCDate()
  end.setUTCDate(1)
  end.setUTCMonth(end.getUTCMonth() + (card.type === 2 ? 1 : 12))
  const lastDay = new Date(Date.UTC(end.getUTCFullYear(), end.getUTCMonth() + 1, 0)).getUTCDate()
  end.setUTCDate(Math.min(dayOfMonth, lastDay))
  Object.assign(card, { status: 1, validFrom: shanghaiTime(now),
    validUntil: card.type === 1 ? null : shanghaiTime(end.getTime() - 8 * 3600000), version: card.version + 1 })
  recordDeduction(card, 6, card.totalCredits, null, card.price, '购卡入账', now)
}

let visualCouponsSeeded = false
let visualAssetsSeeded = false

function seedVisualAssets(owner, now) {
  if (visualAssetsSeeded || owner.userId !== demoMember || env.MOCK_TRANSACTION_SCENARIO !== 'assets-visual') return
  visualAssetsSeeded = true
  const card = cards.get(demoCard)
  card.createTime = shanghaiTime(now - 20 * day)
  card.validFrom = card.createTime
  recordDeduction(card, 6, 10, null, card.price, '购卡入账 · 10 次搏击卡', now - 20 * day)
  card.usedCredits = 1
  recordDeduction(card, 1, -1, null, 0, '预约扣次 · 燃脂搏击', now - 3 * day)
  card.usedCredits = 0
  recordDeduction(card, 2, 1, null, 0, '取消退次 · 燃脂搏击', now - 2 * day)
  card.usedCredits = 1
  recordDeduction(card, 1, -1, null, 0, '预约扣次 · 燃脂搏击', now - day)
  const expiredId = '1847362910283747102'
  cards.set(expiredId, { id: expiredId, userId: demoMember, name: '历史次卡', type: 1, status: 3,
    totalCredits: 10, usedCredits: 9, price: 399, version: 1, createTime: shanghaiTime(now - 210 * day),
    validFrom: shanghaiTime(now - 210 * day), validUntil: shanghaiTime(now - 30 * day) })

  issuePointsCoupon(owner, templates[0].id, now)
  const used = issuePointsCoupon(owner, templates[1].id, now - day)
  if (used) used.status = 1
  const expired = issuePointsCoupon(owner, templates[1].id, now - 10 * day)
  if (expired) expired.status = 2
  return true
}

function assetResponse({ path, method, query, data, owner, header, response, ok, now }) {
  if (!/^\/(card|coupon)\//.test(path)) return
  if (owner.role !== 0) return response(1002, '仅会员可访问')
  let mine = memberCards(owner, now)
  if (seedVisualAssets(owner, now)) mine = memberCards(owner, now)
  if (!visualCouponsSeeded && env.MOCK_TRANSACTION_SCENARIO === 'visual' && owner.userId === demoMember) {
    visualCouponsSeeded = true
    for (const template of templates) issuePointsCoupon(owner, template.id, now)
  }
  const held = coupons.filter((row) => row.userId === owner.userId)
  if (path === '/card/list' && method === 'GET') {
    return ok(paginate(mine.filter((card) => matches(card.status, query.status)).map((card) => cardView(card, now)), query))
  }
  if (path === '/card/deductions' && method === 'GET') {
    if (query.cardId && !mine.some((card) => card.id === query.cardId)) return response(1002, '无权查看扣次流水')
    return ok(paginate(deductions.filter((entry) => mine.some((card) => card.id === entry.cardId) &&
      (!query.cardId || query.cardId === entry.cardId) && matches(entry.type, query.type) &&
      (!query.startDate || entry.createTime.slice(0, 10) >= query.startDate) &&
      (!query.endDate || entry.createTime.slice(0, 10) <= query.endDate)), query))
  }
  if (/^\/card\/\d+$/.test(path) && method === 'GET') {
    const card = cards.get(path.slice(6))
    if (!card) return response(1003, '卡不存在')
    if (card.userId !== owner.userId) return response(1002, '无权查看该会员卡')
    return ok({ ...cardView(card, now), recentDeductions: deductions.filter((entry) => entry.cardId === card.id).slice(0, 5) })
  }
  if (path === '/coupon/my' && method === 'GET') {
    return ok(paginate(held.map((row) => couponView(row, now)).filter((row) => matches(row.status, query.status) &&
      matches(row.type, query.type)).sort((a, b) => a.status - b.status || a.expiredAt.localeCompare(b.expiredAt)), query))
  }
  const receivedCount = (couponId) => held.filter((coupon) => coupon.couponId === couponId).length
  if (path === '/coupon/list' && method === 'GET') {
    return ok(paginate(templates.filter((row) => matches(row.type, query.type) && now <= timestamp(row.endTime)).map((row) => ({
      ...row, receivedCount: receivedCount(row.id), canReceive: row.remainStock > 0 && receivedCount(row.id) < row.perUserLimit,
    })), query))
  }
  if (path === '/coupon/usable' && method === 'GET') {
    const row = schedules.find((item) => item.id === query.scheduleId)
    if (!row) return response(1209, '场次不存在')
    const amount = query.amount === undefined ? row.price : Number(query.amount)
    const quotes = held.map((coupon) => quoteCoupon(owner, coupon, amount, query.cardId, now))
    return ok({ scheduleId: row.id, totalAmount: amount, usable: quotes.filter((coupon) => !coupon.code)
      .sort((a, b) => b.discountAmount - a.discountAmount).slice(0, 10), unusable: quotes.filter((coupon) => coupon.code) })
  }

  if (method !== 'POST' || !['/coupon/receive', '/card/purchase'].includes(path)) return
  const key = header['Idempotency-Key']
  if (!key) return response(1003, '缺少幂等键')
  const operation = path + ':' + owner.userId + ':' + key
  if (writes.has(operation)) return ok(writes.get(operation))
  let result
  if (path === '/coupon/receive') {
    const coupon = templates.find((item) => item.id === data.couponId)
    if (!coupon || now > timestamp(coupon.endTime) || coupon.remainStock === 0 || receivedCount(coupon.id) >= coupon.perUserLimit) {
      return response(1401, '该券不可领取或已达限领')
    }
    const { id: couponId, name, type, thresholdAmount, discountAmount, discountRatio, validDays } = coupon
    const record = { id: id(), userId: owner.userId, couponId, name, type, thresholdAmount, discountAmount, discountRatio,
      status: 0, validFrom: shanghaiTime(now), expiredAt: shanghaiTime(now + validDays * day),
      receivedAt: shanghaiTime(now), usedBookingId: null }
    coupons.push(record)
    coupon.remainStock -= 1
    result = { ...couponView(record, now), userCouponId: record.id, validDays, remainStock: coupon.remainStock }
  } else {
    const { type, credits = 10 } = data
    if (![1, 2, 3].includes(type) || (type === 1 && ![10, 20, 50].includes(credits)) ||
      (data.name !== undefined && (typeof data.name !== 'string' || data.name.length > 50))) return response(1003, '卡类型或次数无效')
    if (owner.userId === '1847362910283746306') return response(1003, '请先绑定手机号再购买会员卡')
    const tail = shanghaiTime(now).replace(/\D/g, '') + '8' + String(serial + 1).padStart(5, '0')
    const card = { id: id(), userId: owner.userId, type, totalCredits: type === 1 ? credits : 0, usedCredits: 0,
      name: data.name || [null, credits + ' 次团课卡', '月卡', '年卡'][type], status: 0, version: 0,
      price: type === 1 ? { 10: 399, 20: 699, 50: 1499 }[credits] : type === 2 ? 299 : 2399,
      createTime: shanghaiTime(now), validFrom: null, validUntil: null, cardNo: 'C' + tail }
    cards.set(card.id, card)
    const orderNo = 'P' + tail
    const payExpireTime = shanghaiTime(now + 900000)
    cardOrders.set(orderNo, { card, userId: owner.userId, createTime: card.createTime, payExpireTime,
      payment: { orderNo, status: 0, channel: 1, payTime: null } })
    result = { cardId: card.id, cardNo: card.cardNo, cardStatus: 0, type, name: card.name, totalCredits: card.totalCredits,
      price: card.price, amount: card.price, paymentOrderNo: orderNo, needPay: true, payExpireTime }
  }
  writes.set(operation, result)
  return ok(result)
}

module.exports = { assetResponse, bookingCard, bookingCoupon, useAssets, returnAssets, cardOrders, activateCard, issuePointsCoupon }
