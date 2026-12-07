const env = require('../config/env')
const { schedules, paginate, scheduleView } = require('./catalog')
const { insertBooking, bookings, preview } = require('./booking')
const { timestamp, shanghaiTime } = require('../services/transaction-time')

const groups = []
const orders = new Map()
const writes = new Map()
let sequence = 0
const id = () => '1847362910300' + String(++sequence).padStart(6, '0')
const active = (group) => group.members.filter((member) => member.status < 2)
const seconds = (value, now) => Math.max(0, Math.ceil((timestamp(value) - now) / 1000))

function release(group, member) {
  group.schedule.groupLocked -= 1
  member.status = member.paid ? 3 : 2
  if (member.payment) member.payment.status = member.paid ? 3 : 2
}

function sweep(now) {
  for (const group of groups) {
    if (group.status !== 0) continue
    const expired = now >= timestamp(group.expireTime) ||
      (!group.members[0].paid && now > timestamp(group.members[0].payExpireTime))
    let released = false
    for (const member of active(group)) {
      if (expired || (!member.paid && now > timestamp(member.payExpireTime))) {
        release(group, member)
        released = true
      }
    }
    if (expired) group.status = 2
    if (released) require('./waitlist').advanceWaitlist(group.schedule, now)
  }
}

function settle(group, now) {
  const paid = active(group).filter((member) => member.paid)
  if (group.status !== 0 || paid.length !== group.minMembers) return
  group.status = 1
  for (const member of paid) {
    group.schedule.groupLocked -= 1
    const booking = insertBooking(member, group.schedule, { ...member.quote, needPay: false,
      totalAmount: group.groupPrice }, now)
    member.status = 1
    member.bookingId = booking.id
  }
}

function counts(group) {
  const rows = active(group)
  return { minMembers: group.minMembers, joinedCount: rows.length, paidCount: rows.filter((member) => member.paid).length }
}

function groupView(group, now) {
  return { id: group.id, groupBuyId: group.id, scheduleId: group.schedule.id, courseName: group.schedule.courseName,
    venueName: group.schedule.venueName, coachName: group.schedule.coachName, startTime: group.schedule.startTime,
    originPrice: group.schedule.price, groupPrice: group.groupPrice, status: group.status, expireTime: group.expireTime,
    remainSeconds: seconds(group.expireTime, now), ...counts(group) }
}

function addMember(target, owner, quote, creating, now) {
  const member = { memberId: id(), userId: owner.userId, nickname: owner.nickname, isCreator: creating, status: 0,
    paid: !quote.needPay, quote, joinedAt: shanghaiTime(now), bookingId: null,
    payExpireTime: shanghaiTime(Math.min(now + 900000, timestamp(target.expireTime), timestamp(target.schedule.startTime))) }
  if (quote.needPay) {
    const paymentId = id()
    const orderNo = 'P' + shanghaiTime(now).replace(/\D/g, '') + '6' + paymentId.slice(-5)
    member.payment = { id: paymentId, orderNo, status: 0, channel: 1, payTime: null }
    orders.set(orderNo, { target, member, userId: member.userId, payment: member.payment, createTime: member.joinedAt })
  }

  target.members.push(member)
  target.schedule.groupLocked = (target.schedule.groupLocked || 0) + 1
  return member
}

let visualSeeded = false

function seedVisualGroups(now) {
  if (env.MOCK_TRANSACTION_SCENARIO !== 'group-messages' || visualSeeded) return
  visualSeeded = true
  const schedule = schedules[0]
  const demo = { userId: '1847362910283746305', nickname: '演示会员' }
  const teammates = [
    { userId: '1847362910300900011', nickname: '陈 *' },
    { userId: '1847362910300900012', nickname: '林 *' },
  ]
  const groupPrice = Math.round(schedule.price * 80) / 100
  const quote = preview(demo, { ...schedule, price: groupPrice }, {}, now)
  const create = (leader, createdAt, expiresAt) => {
    const target = { id: id(), schedule, groupPrice, minMembers: 2, status: 0, members: [],
      expireTime: shanghaiTime(expiresAt) }
    groups.push(target)
    addMember(target, leader, quote, true, createdAt)
    return target
  }
  const pay = (target, member, time) => {
    member.payment.status = 1
    member.payment.payTime = shanghaiTime(time)
    paidGroupOrder({ target, member }, time)
  }
  const expiredAt = now - 60000
  const expired = create(demo, expiredAt - 7200000, expiredAt)
  pay(expired, expired.members[0], expiredAt - 7199000)

  const formed = create(demo, now - 900000, now + 3600000)
  addMember(formed, teammates[0], quote, false, now - 870000)
  for (const member of formed.members) pay(formed, member, now - 600000)

  const pending = create(teammates[1], now, now + 7200000)
  addMember(pending, demo, quote, false, now)

  const discoverable = create(teammates[0], now, now + 7200000)
  pay(discoverable, discoverable.members[0], now)
}

function groupsResponse({ path, method, query, data, owner, header, response, ok, now }) {
  if (!/^\/group-buy(?:\/|$)/.test(path)) return
  if (owner.role !== 0) return response(1002, '仅会员可参与拼团')
  seedVisualGroups(now)
  sweep(now)
  const parts = path.split('/')
  const group = groups.find((item) => item.id === parts[2])
  const mine = (item) => item.members.find((member) => member.userId === owner.userId)
  if (method === 'GET') {
    if (parts[2] === 'my') {
      return ok(paginate(groups.filter((item) => mine(item) && (!query.status || String(item.status) === query.status))
        .map((item) => ({ ...groupView(item, now), role: mine(item).isCreator ? 'creator' : 'member',
          bookingId: mine(item).bookingId, memberStatus: mine(item).status })).reverse(), query))
    }
    if (parts[2] === 'schedule') {
      if (!schedules.some((row) => row.id === parts[3])) return response(1209, '场次不存在')
      return ok(paginate(groups.filter((item) => item.status === 0 && item.schedule.id === parts[3] &&
        active(item).length < item.minMembers).sort((a, b) => a.expireTime.localeCompare(b.expireTime))
        .map((item) => ({ ...groupView(item, now), creatorNickname: item.members[0].nickname, joined: Boolean(mine(item)) })), query))
    }
    if (!group) return response(1003, '拼团不存在')
    return ok({ ...groupView(group, now), members: group.members.map(({ payment, quote, ...member }) => ({
      ...member, paymentOrderId: member.userId === owner.userId && payment ? payment.id : null,
      paymentOrderNo: member.userId === owner.userId && payment ? payment.orderNo : null,
    })) })
  }
  if (method !== 'POST') return
  const creating = path === '/group-buy'
  if (!creating && parts[3] !== 'join') return
  const key = header['Idempotency-Key']
  if (!key) return response(1003, '缺少幂等键')
  const operation = path + ':' + owner.userId + ':' + key
  if (writes.has(operation)) return ok(writes.get(operation))
  if (!creating && (!group || group.status !== 0 || active(group).length >= group.minMembers)) {
    return response(1403, '活动已截止或团席位已满')
  }
  const schedule = creating ? schedules.find((row) => row.id === data.scheduleId) : group.schedule
  if (!schedule) return response(1209, '场次不存在')
  if (creating && timestamp(schedule.startTime) - now <= 1800000) return response(1207, '距开课不足 30 分钟')
  if ((group && mine(group)) || groups.some((item) => item.status === 0 && item.schedule === schedule &&
    active(item).some((member) => member.userId === owner.userId)) || bookings.some((booking) =>
    booking.userId === owner.userId && booking.schedule === schedule && [0, 1].includes(booking.status))) {
    return response(1203, '您已预约或参与该场次拼团')
  }
  if (scheduleView(schedule, now).remain <= 0) return response(1201, '场次剩余名额不足')
  const minMembers = creating ? (data.minMembers ?? 2) : group.minMembers
  if (!Number.isInteger(minMembers) || minMembers < 2 || minMembers > 5) return response(1003, '成团人数需在 2–5 人')
  const groupPrice = group ? group.groupPrice : Math.round(schedule.price * 0.8 * 100) / 100
  const quote = preview(owner, { ...schedule, price: groupPrice }, data, now)
  if (!quote.canBook) return response(quote.failCode, quote.failMsg)
  const target = group || { id: id(), schedule, groupPrice, minMembers, status: 0, members: [],
    expireTime: shanghaiTime(Math.min(now + 7200000, timestamp(schedule.startTime) - 1800000)) }
  if (creating) groups.push(target)
  const member = addMember(target, owner, quote, creating, now)
  settle(target, now)
  const result = { ...groupView(target, now), memberId: member.memberId, memberStatus: member.status,
    payExpireTime: member.payExpireTime, payAmount: quote.payAmount, needPay: quote.needPay,
    paymentOrderId: member.payment?.id || null, paymentOrderNo: member.payment?.orderNo || null,
    bookingId: member.bookingId, grouped: target.status === 1 }
  writes.set(operation, result)
  return ok(result)
}

function paidGroupOrder({ target, member }, now) {
  member.paid = true
  settle(target, now)
}

module.exports = { groupsResponse, orders, sweep, paidGroupOrder }
