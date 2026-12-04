const { payments, expireUnpaid } = require('./booking')
const { shanghaiTime } = require('../services/transaction-time')

const results = new Map()

// 本地请求替身。真实环境由 /payment 接口裁决支付与关单。
function paymentSubstitute({ url, method, data, owner, header, response }) {
  const submit = method === 'POST' && url === '/payment/mock-pay'
  if (!submit && !(method === 'GET' && /^\/payment\/P\d+$/.test(url))) return
  const orderNo = submit ? data.orderNo : url.slice('/payment/'.length)
  const booking = payments.get(orderNo)
  if (!booking) return response(1003, '支付单不存在')
  if (booking.userId !== owner.userId) return response(1002, '无权查看该支付单')
  expireUnpaid(Date.now())
  const payment = booking.payment
  const fields = { ...payment, amount: booking.payAmount, bizType: 2, bookingStatus: booking.status }
  if (!submit) {
    const expireTime = payment.status === 0 && booking.status === 0 ? booking.expireTime : null
    return response(0, 'ok', { ...fields, bizId: booking.id, createTime: booking.createTime, expireTime })
  }
  if (data.channel === 2) return response(1501, '支付通道未开通')
  const key = header['Idempotency-Key']
  if (!key) return response(1003, '缺少幂等键')
  const operation = orderNo + ':' + key
  if (results.has(operation)) return response(0, 'ok', results.get(operation))
  if (payment.status === 1) return response(1203, '该支付单已支付')
  if (payment.status !== 0 || booking.status !== 0 || data.mockResult === 'fail') {
    return response(1404, '支付失败或支付单状态异常，请刷新后重试')
  }
  payment.status = 1
  payment.payTime = shanghaiTime(Date.now())
  booking.status = 1
  const result = { ...fields, ...payment, bookingStatus: booking.status, bookingId: booking.id, pointsEarned: 0 }
  results.set(operation, result)
  return response(0, 'ok', result)
}

module.exports = { paymentSubstitute }
