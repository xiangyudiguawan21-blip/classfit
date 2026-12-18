const env = require('../config/env')
const { paginate, schedules, scheduleView } = require('./catalog')
const { bookings, preview, insertBooking } = require('./booking')
const { waitlistResponse } = require('./waitlist')
const { timestamp, shanghaiTime } = require('../services/transaction-time')
const { types, goals, monthIndex, shiftMonth } = require('../services/training')

const demoMember = '1847362910283746305'
const day = 86400000
const plans = new Map()
const writes = new Map()
const seeded = new Set()
let serial = 920000
const nextId = () => '1847362910291' + String(++serial)

function seedPlan(owner, now) {
  const scenario = env.MOCK_TRAINING_SCENARIO
  if (owner.userId !== demoMember || seeded.has(owner.userId) || !['existing', 'partial'].includes(scenario)) return
  seeded.add(owner.userId)
  const items = ['搏击', '力量', '瑜伽'].map((courseType, index) => ({
    id: nextId(), dayIndex: index + 1, courseType, intensity: 2, status: 0, scheduleId: null, bookingId: null,
  }))
  const plan = { id: nextId(), userId: owner.userId, name: '四周减脂训练计划', goal: '减脂', weeks: 4,
    source: 2, status: 1, items, createTime: shanghaiTime(now) }
  if (scenario === 'partial') {
    items[0].status = 1
    items[1].status = 1
    plan.lastExecution = { planId: plan.id, planStatus: 1, totalCount: 3, successCount: 2, waitlistCount: 1, skippedCount: 0, failedCount: 0,
      items: items.map((item, index) => ({ itemId: item.id, dayIndex: item.dayIndex,
        result: index < 2 ? 'BOOKED' : 'WAITLIST', reason: index === 2 ? '名额已满，已转候补' : '' })) }
  }
  plans.set(plan.id, plan)
}

function summary(plan) {
  return { id: plan.id, name: plan.name, goal: plan.goal, weeks: plan.weeks, status: plan.status, source: plan.source,
    itemCount: plan.items.length, bookedCount: plan.items.filter((item) => item.status === 1 || item.status === 2).length,
    doneCount: plan.items.filter((item) => item.status === 2).length, createTime: plan.createTime }
}

function calendar(owner, month, now) {
  const count = new Date(Date.UTC(Number(month.slice(0, 4)), Number(month.slice(5)), 0)).getUTCDate()
  const rows = bookings.filter((row) => row.userId === owner.userId && [0, 1, 3].includes(row.status) &&
    row.schedule.startTime.startsWith(month))
    .map((row) => ({ bookingId: row.id, status: row.status, ...row.schedule }))
  const today = shanghaiTime(now).slice(0, 10)
  if (owner.userId === demoMember && month === today.slice(0, 7)) {
    for (const offset of [0, 1, 2, 3, 6, 9, 12, 15]) {
      const date = shanghaiTime(now - offset * day).slice(0, 10)
      if (date.startsWith(month)) rows.push({ courseName: offset % 2 ? '力量入门' : '燃脂搏击',
        coachName: 'Leo', venueName: '滨江场馆', startTime: date + ' 19:30:00', endTime: date + ' 20:30:00', status: 3, durationMinutes: 60 })
    }
    rows.push({ courseName: '体能基础', coachName: '林教练', venueName: '城西场馆',
      startTime: today + ' 20:30:00', endTime: today + ' 21:15:00', status: 1, durationMinutes: 45 })
  }
  const days = Array.from({ length: count }, (_, index) => {
    const date = month + '-' + String(index + 1).padStart(2, '0')
    const items = rows.filter((row) => row.startTime.startsWith(date)).sort((a, b) => a.startTime.localeCompare(b.startTime))
    return { date, items, hasTraining: items.length > 0, bookingCount: items.length }
  })
  return { rows, days }
}

function executePlan(plan, context) {
  const { owner, data, now } = context
  const start = data.startDate || shanghaiTime(now + day).slice(0, 10)
  const origin = timestamp(start + ' 00:00:00')
  const results = []
  for (const [index, item] of plan.items.entries()) {
    if (item.status !== 0 || item.waitlistId) continue
    const date = shanghaiTime(origin + (item.dayIndex - 1) * day).slice(0, 10)
    const options = schedules.filter((row) => row.courseType === types.indexOf(item.courseType) + 1 &&
      row.startTime.startsWith(date) && timestamp(row.startTime) > now && scheduleView(row, now).status !== 0)
    const row = options.find((candidate) => candidate.bookedCount < candidate.capacity) || options[0]
    const result = { itemId: item.id, dayIndex: item.dayIndex }
    if (!row) {
      item.status = 3
      result.result = 'SKIPPED'; result.reason = '当天无可约场次'
    } else {
      const quote = preview(owner, row, { cardId: data.cardId }, now)
      if (quote.canBook) {
        const booking = insertBooking(owner, row, quote, now)
        Object.assign(item, { status: 1, scheduleId: row.id, bookingId: booking.id, courseName: row.courseName,
          startTime: row.startTime, venueName: row.venueName })
        Object.assign(result, { result: 'BOOKED', scheduleId: row.id, bookingId: booking.id })
      } else if (quote.failCode === 1201 && data.autoWaitlist !== false) {
        const waitlist = waitlistResponse({ ...context, path: '/waitlist', data: { scheduleId: row.id } }).data
        if (waitlist.code === 0) {
          Object.assign(item, { waitlistId: waitlist.data.waitlistId, scheduleId: row.id, startTime: row.startTime, venueName: row.venueName })
          Object.assign(result, { result: 'WAITLIST', scheduleId: row.id, waitlistId: waitlist.data.waitlistId })
        } else Object.assign(result, { result: 'FAILED', reason: waitlist.msg })
      } else Object.assign(result, { result: 'FAILED', reason: quote.failMsg })
    }
    results[index] = result
  }
  const items = results.filter(Boolean)
  const count = (type) => items.filter((item) => item.result === type).length
  plan.status = 1
  plan.lastExecution = { planId: plan.id, planStatus: plan.status, totalCount: items.length, successCount: count('BOOKED'),
    waitlistCount: count('WAITLIST'), skippedCount: count('SKIPPED'), failedCount: count('FAILED'), items }
  return plan.lastExecution
}

function trainingResponse(context) {
  const { path, method, owner, response, ok, query, data, header, now } = context
  if (!/^\/(?:training|plan)(?:\/|$)/.test(path)) return
  if (owner.role !== 0) return response(1002, '仅会员可使用训练计划')
  if (method === 'GET' && ['/training/calendar', '/training/stats'].includes(path)) {
    const currentMonth = shanghaiTime(now).slice(0, 7)
    const month = query.month || currentMonth
    if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(month) || Math.abs(monthIndex(month) - monthIndex(currentMonth)) > 3) {
      return response(1003, '月份无效或超出可查询范围')
    }
    const { rows, days } = calendar(owner, month, now)
    const done = rows.filter((item) => item.status === 3)
    if (path.endsWith('/calendar')) return ok({ month, totalCount: rows.length, doneCount: done.length, days })
    const previous = calendar(owner, shiftMonth(month, -1), now).rows.filter((item) => item.status === 3)
    const minutes = (entries) => entries.reduce((total, item) => total + item.durationMinutes, 0)
    const dates = new Set(done.map((item) => item.startTime.slice(0, 10)))
    let streakDays = 0
    while (dates.has(shanghaiTime(now - streakDays * day).slice(0, 10))) streakDays += 1
    return ok({ month, totalCount: rows.length, doneCount: done.length, totalMinutes: minutes(done), totalCalories: minutes(done) * 7,
      streakDays, compareLastMonth: { countDiff: done.length - previous.length, minutesDiff: minutes(done) - minutes(previous) } })
  }
  seedPlan(owner, now)
  const mine = [...plans.values()].reverse().filter((item) => item.userId === owner.userId)
  if (path === '/plan/list' && method === 'GET') {
    return ok(paginate(mine.filter((item) => !query.status || String(item.status) === query.status).map(summary), query))
  }
  if (path === '/plan' && method === 'POST') {
    if (data.draftId) {
      const idempotencyKey = header['Idempotency-Key']
      if (!idempotencyKey) return response(1003, '缺少幂等键')
      const key = 'draft:' + owner.userId + ':' + idempotencyKey
      if (writes.has(key)) return ok(writes.get(key))
      const drafts = require('./training-drafts')
      const entry = drafts.lookup(data.draftId)
      if (!entry || entry.expires <= now) return response(1003, '训练计划草稿已过期，请重新生成')
      if (entry.userId !== owner.userId) return response(1002, '无权确认该训练计划草稿')
      const { name, goal, weeks, items } = entry.draft
      const id = nextId()
      const createTime = shanghaiTime(now)
      const rows = items.map((item) => ({ ...item, id: nextId(), status: 0, scheduleId: null, bookingId: null }))
      plans.set(id, { id, userId: owner.userId, name, goal, weeks, status: 1, source: 1, createTime, items: rows })
      const result = { planId: id, draftId: data.draftId, status: 1, source: 1, itemCount: rows.length, createTime }
      writes.set(key, result)
      drafts.consume(data.draftId)
      return ok(result)
    }
    const { name, goal, items, weeks = 1 } = data
    if (!name?.trim() || name.trim().length > 100 || !goals.includes(goal) || !Number.isInteger(weeks) || weeks < 1 || weeks > 12 ||
      !Array.isArray(items) || items.length < 1 || items.length > 28 ||
      items.some((item) => !item || !Number.isInteger(item.dayIndex) || item.dayIndex < 1 || item.dayIndex > 7 || !types.includes(item.courseType))) {
      return response(1003, '计划参数不完整')
    }
    if (mine.some((item) => item.name === name.trim() && item.status < 2)) return response(1203, '已存在同名进行中计划')
    const id = nextId()
    const createTime = shanghaiTime(now)
    const rows = items.map((item) => ({ ...item, id: nextId(), status: 0, scheduleId: null, bookingId: null })).sort((a, b) => a.dayIndex - b.dayIndex)
    plans.set(id, { id, userId: owner.userId, name: name.trim(), goal, weeks, status: 0, source: 2, createTime, items: rows })
    return ok({ planId: id, status: 0, source: 2, itemCount: rows.length, createTime })
  }
  const match = /^\/plan\/(\d+)(\/execute)?$/.exec(path)
  if (!match) return
  const plan = plans.get(match[1])
  if (!plan) return response(1003, '计划不存在')
  if (plan.userId !== owner.userId) return response(1002, '非本人计划')
  if (!match[2] && method === 'GET') return ok({ ...summary(plan), items: plan.items, finishedCount: summary(plan).doneCount, lastExecution: plan.lastExecution })
  if (!match[2] && method === 'DELETE') {
    if (plan.status > 1) return response(1003, '当前计划状态不可放弃')
    plan.status = 3
    for (const item of plan.items) if (item.status === 0) item.status = 3
    return ok({ planId: plan.id, status: 3, keptBookingCount: plan.items.filter((item) => item.bookingId).length, abandonTime: shanghaiTime(now) })
  }
  if (match[2] && method === 'POST') {
    const idempotencyKey = header['Idempotency-Key']
    const key = owner.userId + ':' + plan.id + ':' + idempotencyKey
    if (idempotencyKey && writes.has(key)) return ok(writes.get(key))
    if (plan.status > 1) return response(1003, '当前计划状态不可执行')
    if (plan.lastExecution) return response(1203, '计划已执行，请勿重复操作')
    if (data.startDate && (!/^\d{4}-\d{2}-\d{2}$/.test(data.startDate) || !Number.isFinite(timestamp(data.startDate + ' 00:00:00')))) {
      return response(1003, '计划开始日期无效')
    }
    const result = executePlan(plan, context)
    if (idempotencyKey) writes.set(key, result)
    return ok(result)
  }
}

module.exports = { trainingResponse }
