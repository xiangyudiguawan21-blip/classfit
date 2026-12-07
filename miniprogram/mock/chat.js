const { uuidV4 } = require('../services/uuid')
const { shanghaiTime } = require('../services/transaction-time')
const { createFixture } = require('./training-drafts')

const conversations = new Map()
const interruptedPrompts = new Set()

function chatResponse({ path, method, query, owner, ok, response }) {
  if (path === '/chat/sessions' && method === 'GET') {
    const page = Number(query.page || 1)
    const pageSize = Number(query.pageSize || 20)
    const entries = [...conversations.values()].filter((row) => row.owner === owner.userId)
      .sort((a, b) => b.lastActiveTime.localeCompare(a.lastActiveTime))
    return ok({ total: entries.length, pages: Math.ceil(entries.length / pageSize),
      records: entries.slice((page - 1) * pageSize, page * pageSize).map(({ sessionId, title, messages, lastActiveTime }) => ({
        sessionId, title, lastActiveTime, lastMessage: messages[messages.length - 1].content, messageCount: messages.length,
      })) })
  }
  const deleting = path.startsWith('/chat/session/') && method === 'DELETE'
  if (!(deleting || path === '/chat/history' && method === 'GET')) return
  const sessionId = deleting ? decodeURIComponent(path.slice('/chat/session/'.length)) : query.sessionId
  const conversation = conversations.get(sessionId)
  if (!conversation) return response(1003, '会话不存在')
  if (conversation.owner !== owner.userId) return response(1002, '无权限查看此会话')
  if (deleting) {
    conversations.delete(sessionId)
    return ok({ sessionId, deleted: true })
  }
  const { messages } = conversation
  const cursor = query.beforeMessageId && messages.findIndex((row) => row.messageId === query.beforeMessageId)
  const end = Number.isInteger(cursor) && cursor >= 0 ? cursor : messages.length
  const begin = Math.max(0, end - Number(query.limit || 20))
  return ok({ sessionId, hasMore: begin > 0, messages: messages.slice(begin, end) })
}

function start(owner, { sessionId: previous, message }, emit, disconnected) {
  const conversation = previous && conversations.get(previous)
  if (previous && conversation?.owner !== owner) {
    emit({ type: 'error', data: { code: 1003, message: '会话已失效，请新建会话' } })
    return () => {}
  }
  const sessionId = previous || 'sess_' + uuidV4()
  const messageId = 'msg_' + uuidV4()
  const trigger = owner + ':' + message
  const interrupt = message.includes('模拟断线') && !interruptedPrompts.has(trigger)
  const plan = /计划|模拟断线/.test(message)
  const stretching = /拉伸|放松|训练后/.test(message)
  const compare = /搏击|瑜伽/.test(message)
  const greeting = /^(?:你好(?:呀|啊|吗)?|您好|嗨|哈喽|hello|hi)[！!。？?～~\s]*$/i.test(message.trim())
  const tool = plan ? 'build_plan_draft' : stretching ? 'query_fitness_knowledge' : ''
  const sources = stretching && !plan ? [{ docId: 'mock_training_guide', title: '训练后拉伸指南（Mock）', score: 0.91 }] : []
  let intro = '你想了解哪类课程、上课时段，还是想制定训练计划？'
  let followUp = ''
  if (plan) {
    intro = '好的！根据你的训练目标，我建议每周安排三次课程。'
    followUp = '可以先核对训练草稿，确认后再创建正式计划。'
  } else if (greeting) {
    intro = '你好！我可以帮你了解课程、比较课型，或拟一份训练计划。'
    followUp = '今天想先聊什么？'
  } else if (stretching) {
    intro = '训练结束后可以从缓和活动开始，'
    followUp = '再按自己的活动范围进行轻柔拉伸。'
  } else if (compare) {
    intro = '搏击课以拳腿动作和间歇训练为主，瑜伽课更侧重呼吸、活动度和控制。'
    followUp = '可以在课程库按课型查看课程简介。'
  }
  let index = 0
  const steps = [
    ...(tool ? [
      () => emit({ type: 'tool_call', data: { tool } }),
      () => emit({ type: 'tool_result', data: { tool, result: { sources } } }),
    ] : []),
    () => emit({ type: 'answer', data: { delta: intro } }),
    () => {
      if (interrupt) {
        interruptedPrompts.add(trigger)
        clearInterval(timer)
        disconnected()
        return
      }
      if (followUp) emit({ type: 'answer', data: { delta: followUp } })
      if (plan) emit({ type: 'plan', data: createFixture(owner, Date.now()) })
    },
    () => {
      const createTime = shanghaiTime(Date.now())
      const row = conversation || { sessionId, owner, title: message.slice(0, 24), messages: [] }
      row.messages.push({ messageId: 'msg_' + uuidV4(), role: 'user', content: message, createTime },
        { messageId, role: 'assistant', content: intro + followUp, sources, createTime })
      row.lastActiveTime = createTime
      conversations.set(sessionId, row)
      emit({ type: 'done', data: { sessionId, messageId, suggestions: stretching ? [] : ['训练后怎么拉伸？'] } })
      clearInterval(timer)
    },
  ]
  const timer = setInterval(() => steps[index++](), 230)
  return () => clearInterval(timer)
}

module.exports = { chatResponse, start }
