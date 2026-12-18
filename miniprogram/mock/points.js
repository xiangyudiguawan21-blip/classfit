const { paginate } = require('./catalog')
const { bookings } = require('./booking')
const { issuePointsCoupon } = require('./assets')
const { shanghaiTime, timestamp } = require('../services/transaction-time')

const demoMember = '1847362910283746305'
const goods = [
  { id: '1847362910283747701', name: '满 39 减 10 券', couponId: '1847362910283746901', couponName: '满 39 减 10', costPoints: 200, stock: 18 },
  { id: '1847362910283747702', name: '满 99 享 9 折券', couponId: '1847362910283746902', couponName: '满 99 享 9 折', costPoints: 800, stock: 6 },
]
const states = new Map()
const exchanges = new Map()
const day = 86400000
let serial = 990000
const nextId = () => '1847362910290' + String(++serial)

function record(state, type, changePoints, remark, now) {
  state.points += changePoints
  state.records.unshift({ id: nextId(), type, changePoints, balance: state.points, remark, createTime: shanghaiTime(now) })
}

function getState(owner, now) {
  if (!states.has(owner.userId)) {
    const state = { points: 0, records: [], signed: '', days: 0, credited: new Set() }
    if (owner.userId === demoMember) {
      record(state, 5, 865, '演示积分', now - 10 * day)
      record(state, 3, -200, '积分兑换 · 满减优惠券', now - 4 * day)
      for (let offset = 3; offset > 0; offset--) record(state, 2, 5, '每日签到奖励', now - offset * day)
      state.signed = shanghaiTime(now - day).slice(0, 10)
      state.days = 3
    }
    states.set(owner.userId, state)
  }
  const state = states.get(owner.userId)
  for (const booking of bookings) {
    if (booking.userId !== owner.userId || booking.status !== 3 || state.credited.has(booking.id)) continue
    state.credited.add(booking.id)
    record(state, 1, 10, '完课奖励 · ' + booking.schedule.courseName, timestamp(booking.checkinTime) || now)
  }
  return state
}

function pointsResponse({ path, method, query, data, owner, header, response, ok, now }) {
  if (!path.startsWith('/points/')) return
  if (owner.role !== 0) return response(1002, '仅会员可使用积分')
  const state = getState(owner, now)
  const serverTime = shanghaiTime(now)
  const today = serverTime.slice(0, 10)
  const yesterday = shanghaiTime(now - day).slice(0, 10)
  if (path === '/points/balance' && method === 'GET') {
    const totalEarned = state.records.reduce((total, row) => total + Math.max(0, row.changePoints), 0)
    return ok({ points: state.points, todaySigned: state.signed === today, continuousDays: [today, yesterday].includes(state.signed) ? state.days : 0,
      totalEarned, totalSpent: totalEarned - state.points, expiringPoints: 0, serverTime })
  }
  if (path === '/points/records' && method === 'GET') {
    const rows = state.records.filter((row) => (!query.type || String(row.type) === query.type) &&
      (!query.startDate || row.createTime.slice(0, 10) >= query.startDate) &&
      (!query.endDate || row.createTime.slice(0, 10) <= query.endDate))
    return ok(paginate(rows.slice().sort((a, b) => b.createTime.localeCompare(a.createTime) || b.id.localeCompare(a.id)), query))
  }
  if (path === '/points/goods' && method === 'GET') {
    return ok(paginate(goods.map((row) => ({ ...row, status: 1, canExchange: row.stock > 0 && state.points >= row.costPoints })), query))
  }
  if (path === '/points/sign-in' && method === 'POST') {
    if (state.signed === today) return response(1203, '今日已签到')
    state.days = state.signed === yesterday ? state.days + 1 : 1
    state.signed = today
    record(state, 2, 5, '每日签到奖励', now)
    return ok({ signed: true, points: state.points, changePoints: 5, continuousDays: state.days, reward: 5, signDate: today })
  }
  if (path === '/points/exchange' && method === 'POST') {
    const key = owner.userId + ':' + (header['Idempotency-Key'] || data.goodsId + ':' + today)
    if (exchanges.has(key)) return ok(exchanges.get(key))
    const row = goods.find((good) => good.id === data.goodsId)
    if (!row) return response(1003, '商品已下架')
    if (state.points < row.costPoints) return response(1402, '还差 ' + (row.costPoints - state.points) + ' 积分')
    if (!row.stock) return response(1406, '商品已兑完')
    const coupon = issuePointsCoupon(owner, row.couponId, now)
    if (!coupon) return response(1406, '优惠券已兑完')
    row.stock -= 1
    record(state, 3, -row.costPoints, '积分兑换 · ' + row.name, now)
    const result = { exchangeId: nextId(), goodsId: row.id, costPoints: row.costPoints, status: 1,
      points: state.points, userCouponId: coupon.id, couponName: coupon.name, createTime: serverTime }
    exchanges.set(key, result)
    return ok(result)
  }
}

module.exports = { pointsResponse }
