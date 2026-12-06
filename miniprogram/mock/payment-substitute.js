const env = require('../config/env')
const { payments, expireUnpaid, notifyBooked } = require('./booking')
const { cardOrders, activateCard } = require('./assets')
const { shanghaiTime, timestamp } = require('../services/transaction-time')

const results = new Map()
const demoFailures = new Set()

// 本地请求替身。真实环境由 /payment 接口裁决支付与关单。
function paymentSubstitute({ url, method, data, owner, header, response }) {
  const submit = method === 'POST' && url === '/payment/mock-pay'
  if (!submit && !(method === 'GET' && /^\/payment\/P\d+$/.test(url))) return
  const orderNo = submit ? data.orderNo : url.slice('/payment/'.length)
  const booking = payments.get(orderNo)
  const purchase = cardOrders.get(orderNo)
  const groups = require('./groups')
  const groupOrder = groups.orders.get(orderNo)
  const order = booking || purchase || groupOrder
  if (!order) return response(1003, '支付单不存在')
  if (order.userId !== owner.userId) return response(1002, '无权查看该支付单')
  const now = Date.now()
  expireUnpaid(now)
  groups.sweep(now)
  const { payment } = order
  if (purchase && payment.status === 0 && now > timestamp(purchase.payExpireTime)) payment.status = 2
  const fields = () => groupOrder ?
    { ...payment, amount: groupOrder.member.quote.payAmount, bizType: 3, bizId: groupOrder.target.id } :
    ({ ...payment, amount: booking ? booking.payAmount : purchase.card.price,
    bizType: booking ? 2 : 1, bizId: booking ? booking.id : purchase.card.id,
    bookingStatus: booking ? booking.status : null, cardStatus: purchase ? purchase.card.status : null })
  if (!submit) {
    const expireTime = booking && payment.status === 0 && booking.status === 0 ? booking.expireTime : null
    return response(0, 'ok', { ...fields(), createTime: order.createTime, expireTime })
  }
  if (data.channel === 2) return response(1501, '支付通道未开通')
  const key = header['Idempotency-Key']
  if (!key) return response(1003, '缺少幂等键')
  const operation = orderNo + ':' + key
  if (results.has(operation)) return response(0, 'ok', results.get(operation))
  if (payment.status === 1) return response(1203, '该支付单已支付')
  if (payment.status !== 0 || (booking && booking.status !== 0) || data.mockResult === 'fail') {
    return response(1404, '支付失败或支付单状态异常，请刷新后重试')
  }
  if (env.MOCK_TRANSACTION_SCENARIO === 'payment-failure' && !demoFailures.has(orderNo)) {
    demoFailures.add(orderNo)
    return response(1404, '本次模拟支付失败，请在当前支付单重试')
  }
  payment.status = 1
  payment.payTime = shanghaiTime(now)
  if (booking) {
    booking.status = 1
    notifyBooked(booking)
  } else if (purchase) {
    activateCard(purchase, now)
  } else {
    groups.paidGroupOrder(groupOrder, now)
  }
  const result = { ...fields(), ...(booking ? { bookingId: booking.id } : purchase ? { cardId: purchase.card.id } : {}), pointsEarned: 0 }
  results.set(operation, result)
  return response(0, 'ok', result)
}

module.exports = { paymentSubstitute }
