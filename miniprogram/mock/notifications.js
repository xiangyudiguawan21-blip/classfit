const { paginate } = require('./catalog')
const { shanghaiTime } = require('../services/transaction-time')
const { templateKeys, results: allowedResults } = require('../services/subscriptions')

const messages = new Map()
const demoMember = '1847362910283746305'
let serial = 0

function inbox(userId) {
  if (!messages.has(userId)) messages.set(userId, [])
  const rows = messages.get(userId)
  if (userId === demoMember && !rows.length) rows.push({
    id: '1847362910283747601', type: 4, title: '欢迎使用 ClassFit', content: '预约和候补的状态更新会发送到这里。',
    createTime: shanghaiTime(Date.now()), isRead: false, bizType: null, bizId: null,
  })
  return rows
}

function notify(userId, type, title, content, bizType, bizId) {
  inbox(userId).unshift({ id: '1847362910287' + String(++serial).padStart(6, '0'), type, title, content,
    bizType, bizId, isRead: false, createTime: shanghaiTime(Date.now()) })
}

function unread(rows) {
  const byType = { 1: 0, 2: 0, 3: 0, 4: 0, 5: 0, 6: 0 }
  let total = 0
  for (const row of rows) if (!row.isRead) {
    byType[row.type] += 1
    total += 1
  }
  return { total, byType }
}

function notificationsResponse({ path, method, query, data, owner, response, ok }) {
  if (path === '/subscribe' && method === 'POST') {
    const { templateIds, results, scene } = data
    if (!Array.isArray(templateIds) || templateIds.length < 1 || templateIds.length > 3 ||
      new Set(templateIds).size !== templateIds.length || templateIds.some((id) => !templateKeys.includes(id)) ||
      (results !== undefined && (!Array.isArray(results) || results.length !== templateIds.length ||
        results.some((result) => !allowedResults.includes(result)))) ||
      (scene !== undefined && !['booking', 'waitlist', 'card', 'review'].includes(scene))) {
      return response(1003, '订阅模板或授权结果无效')
    }
    return ok({ subscribed: templateIds.filter((_, i) => results && results[i] === 'accept'),
      rejected: templateIds.filter((_, i) => !results || results[i] !== 'accept') })
  }
  if (!path.startsWith('/notification/')) return
  const rows = inbox(owner.userId)
  if (path === '/notification/unread-count' && method === 'GET') return ok(unread(rows))
  if (path === '/notification/list' && method === 'GET') {
    if (query.type && !/^[1-6](,[1-6])*$/.test(query.type)) return response(1003, '消息类型无效')
    return ok(paginate(rows.filter((row) => (!query.type || query.type.split(',').includes(String(row.type))) &&
      (query.isRead === undefined || String(row.isRead) === query.isRead)), query))
  }
  if (path === '/notification/read' && method === 'PUT') {
    const { ids, all, type } = data
    const selected = Array.isArray(ids) && ids.length > 0 && ids.length <= 100
    if (Boolean(all) === selected || (ids !== undefined && !selected) ||
      (type !== undefined && (!all || !Number.isInteger(type) || type < 1 || type > 6))) {
      return response(1003, '请指定消息或全部已读')
    }
    if (selected && ids.some((id) => !rows.some((row) => row.id === id))) return response(1002, '无权操作该消息')
    const updates = rows.filter((row) => !row.isRead && (selected ? ids.includes(row.id) : (!type || row.type === type)))
    updates.forEach((row) => { row.isRead = true })
    return ok({ updated: updates.length, unreadCount: unread(rows).total })
  }
}

module.exports = { notificationsResponse, notify }
