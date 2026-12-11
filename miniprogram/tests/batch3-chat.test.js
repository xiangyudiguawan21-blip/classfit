const assert = require('node:assert/strict')
const { beforeEach, test } = require('node:test')
const { setTimeout: wait } = require('node:timers/promises')
const env = require('../config/env')
const chat = require('../services/chat-stream')
const { readDraft, saveDraft, removeDraft } = require('../services/chat-drafts')
const { shanghaiTime } = require('../services/transaction-time')
const { sseParser } = require('../services/chat-events')
const { request } = require('../services/request')
const { login } = require('../services/auth')
const { getSession, saveSession, clearSession } = require('../services/session')

const userId = '1847362910283746305'
const message = '帮我制定每周三次的减脂训练计划'
const read = (path, query) => request({ path, query })
const bytes = (source) => Uint8Array.from(Buffer.from(source, 'utf8')).buffer
const done = (id = 'msg_reply') => ({ type: 'done', data: { sessionId: 'sess_1', messageId: id } })

function page(route) {
  let instance
  global.Page = (definition) => {
    instance = { ...definition, data: structuredClone(definition.data),
      setData(values) { Object.assign(this.data, values) } }
  }
  const file = require.resolve('../pages/member/' + route + '/index')
  delete require.cache[file]
  require(file)
  return instance
}

async function settle(instance) {
  for (let tries = 0; tries < 100 && instance.data.busy; tries++) await wait(30)
  assert.equal(instance.data.busy, false, '等待流结束')
}

beforeEach(() => {
  const storage = new Map()
  env.USE_MOCK = true
  env.MOCK_TRAINING_SCENARIO = 'empty'
  env.BASE_URL = 'https://classfit.invalid'
  env.WS_URL = 'wss://classfit.invalid/ws/chat'
  global.wx = {
    getStorageSync: (key) => storage.get(key),
    setStorageSync: (key, value) => storage.set(key, value),
    removeStorageSync: (key) => storage.delete(key),
    setNavigationBarTitle() {},
  }
  clearSession()
})

test('分块解析保留跨字节中文、CRLF、多行 data 和显式事件 ID', () => {
  const received = []
  const parser = sseParser((frame) => received.push(frame))
  const source = new Uint8Array(bytes(': ping\r\n\r\nid: 1\r\nevent: answer\r\ndata: {\r\ndata: "delta":"中文💪"}\r\n\r\n'))
  source.forEach((byte) => parser.push(Uint8Array.of(byte).buffer))
  parser.finish()
  assert.deepEqual(received, [{ type: 'answer', data: { delta: '中文💪' }, id: '1', requestId: undefined }])
})

test('WS 使用一次性票据与鉴权，断线重连补历史且不重发消息', async () => {
  env.USE_MOCK = false
  saveSession({ userId, role: 0, token: 'test-token' }, 'password')
  let tickets = 0
  const sent = []
  const connections = []
  const remote = [
    { messageId: 'msg_anchor', role: 'assistant', content: '上一轮' },
    { messageId: 'msg_user', role: 'user', content: message },
    { messageId: 'msg_reply', role: 'assistant', content: '完整回答' },
  ]
  wx.request = (options) => {
    assert.equal(options.header.Authorization, 'Bearer test-token')
    const data = options.url.includes('/chat/sessions?') ? { wsTicket: 'ticket-' + ++tickets } :
      { messages: remote, hasMore: false }
    options.success({ statusCode: 200, data: { code: 0, data } })
  }
  wx.connectSocket = (options) => {
    const callbacks = {}
    connections.push(options)
    const task = {
      onOpen: (callback) => { queueMicrotask(callback) },
      onClose: (callback) => { callbacks.close = callback },
      onError() {},
      onMessage: (callback) => { callbacks.message = callback },
      close: () => callbacks.close?.(),
      send(options) {
        const payload = JSON.parse(options.data)
        sent.push(payload)
        callbacks.message({ data: JSON.stringify({ type: 'answer', requestId: 'unrelated', data: { delta: '错轮次' } }) })
        callbacks.message({ data: JSON.stringify({ type: 'answer', requestId: payload.requestId, data: { delta: '部分' } }) })
        callbacks.close()
      },
    }
    return task
  }
  const assistant = page('assistant')
  assistant.onShow()
  assistant.setData({ sessionId: 'sess_1', title: '旧会话', messages: [remote[0]], input: message })
  await assistant.send()
  assert.equal(assistant.data.live.text, '部分')
  await settle(assistant)
  assert.equal(connections.length, 2)
  assert.deepEqual(connections.map(({ url }) => new URL(url).searchParams.get('ticket')), ['ticket-1', 'ticket-2'])
  assert.equal(connections[0].header.Authorization, 'Bearer test-token')
  assert.equal(sent.length, 1)
  assert.deepEqual(assistant.data.messages.map(({ answerText, fromKnowledge, ...row }) => row), remote)
  assert.equal(assistant.data.failed, false)
})

test('SSE 回退按 chunk 交付六类事件，并带设备 ID 和 Bearer', async () => {
  env.USE_MOCK = false
  saveSession({ userId, role: 0, token: 'test-token' }, 'password')
  const frames = [
    { type: 'tool_call', data: { tool: 'build_plan_draft' } },
    { type: 'tool_result', data: { result: { sources: [{ docId: 'doc_1', title: '训练说明' }] } } },
    { type: 'error', data: { code: 1501, recoverable: true, message: '已切换基础检索' } },
    { type: 'answer', data: { delta: '燃脂建议' } },
    { type: 'plan', data: { draftId: 'draft_1', expireAt: '2026-12-06 23:45:00', items: [] } },
    done(),
  ]
  const wire = new Uint8Array(bytes(frames.map(({ type, data }) => 'event: ' + type + '\ndata: ' + JSON.stringify(data) + '\n\n').join('')))
  let tickets = 0
  wx.connectSocket = (options) => ({
    onOpen() {},
    onClose() {},
    onError(callback) { queueMicrotask(callback) },
    close() { assert.match(options.url, /ticket=ticket-\d$/) },
  })
  wx.request = (options) => {
    if (options.url.includes('/chat/sessions?')) {
      options.success({ statusCode: 200, data: { code: 0, data: { wsTicket: 'ticket-' + ++tickets } } })
      return
    }
    assert.match(options.url, /\/chat$/)
    assert.equal(options.enableChunked, true)
    assert.equal(options.header.Authorization, 'Bearer test-token')
    assert.equal(options.header.Accept, 'text/event-stream')
    assert.match(options.header['X-Device-Id'], /^[\da-f-]{36}$/)
    return { abort() {}, onChunkReceived(onChunk) {
      queueMicrotask(() => {
        for (let index = 0; index < wire.length; index += 7) onChunk({ data: wire.slice(index, index + 7).buffer })
        options.success({ statusCode: 200, data: wire.buffer, header: { 'content-type': 'text/event-stream' } })
      })
    } }
  }
  const observed = []
  const scope = { active: true, userId }
  await chat.startChat({ message }, 'request-1', scope, (frame) => observed.push(frame),
    () => assert.deepEqual(observed.map(({ type, data }) => ({ type, data })), frames))
  assert.equal(observed.length, 6)
  assert.equal(tickets, 2)
})

test('显式事件 ID 与历史去重，重复文本增量按原样保留', () => {
  saveSession({ userId, role: 0, token: 'test-token' }, 'password')
  const assistant = page('assistant')
  assistant.onShow()
  const scope = assistant.scope = { active: true, userId }
  assistant.turn = { message, text: '', seen: new Set(), sources: [], schedules: [] }
  const event = { type: 'answer', data: { delta: '加油' }, id: 'frame_1' }
  assistant.receive(scope, event)
  assistant.receive(scope, event)
  assistant.receive(scope, { ...event, id: null })
  assistant.receive(scope, done())
  assistant.receive(scope, done())
  assert.equal(assistant.data.messages.length, 2)
  assert.equal(assistant.data.messages[1].content, '加油加油')
})

test('Mock 从正式入口收到 plan，预览采用后返回训练列表，并可回看与清空会话', async () => {
  await login({ phone: '13800000003', password: 'ClassFit@123' })
  const entry = page('booking')
  let destination
  wx.navigateTo = ({ url }) => { destination = url }
  entry.openAssistant()
  assert.equal(destination, '/pages/member/assistant/index')
  const assistant = page('assistant')
  assistant.onShow()
  assistant.setData({ input: message })
  await assistant.send()
  await settle(assistant)
  assert.equal(assistant.data.messages.length, 2)
  const sessionId = assistant.data.sessionId
  const draft = assistant.data.draft
  assert.equal(draft.items.length, 3)
  assert.equal((await read('/plan/list')).records.length, 0)

  let preview
  wx.navigateTo = ({ url, events, success, complete }) => {
    assert.equal(url, '/pages/member/plan-create/index?preview=assistant')
    preview = page('plan-create')
    const listeners = {}
    preview.getOpenerEventChannel = () => ({
      on: (name, callback) => { listeners[name] = callback },
      emit: (name) => events[name](),
    })
    preview.onLoad({ preview: 'assistant' })
    preview.onShow()
    success({ eventChannel: { emit: (name, value) => listeners[name](value) } })
    complete()
  }
  assistant.preview()
  assert.equal(preview.data.draft.draftId, draft.draftId)
  let backed
  wx.navigateBack = () => { backed = true }
  preview.leave()
  assert.equal(backed, true)
  assert.equal(assistant.data.draft.draftId, draft.draftId)
  assert.equal((await read('/plan/list')).records.length, 0)
  assistant.newSession()
  assert.equal(assistant.data.draft, null)
  await assistant.toggleSessions()
  await assistant.selectSession({ currentTarget: { dataset: { id: sessionId, title: message } } })
  assert.equal(assistant.data.draft.draftId, draft.draftId)
  const reopened = page('assistant')
  reopened.onShow()
  await reopened.selectSession({ currentTarget: { dataset: { id: sessionId, title: message } } })
  assert.equal(reopened.data.draft.draftId, draft.draftId)
  assistant.preview()
  assert.equal(preview.data.draft.draftId, draft.draftId)
  wx.switchTab = ({ url }) => { destination = url }
  await preview.submit()
  assert.equal(destination, '/pages/member/training/index')
  assert.equal(assistant.data.draft, null)
  const training = page('training')
  await training.onShow()
  assert.equal(training.data.plans[0].name, draft.name)
  assistant.newSession()
  await assistant.toggleSessions()
  assert.ok(assistant.data.sessions.some((row) => row.sessionId === sessionId))
  await assistant.selectSession({ currentTarget: { dataset: { id: sessionId, title: message } } })
  assert.equal(assistant.data.messages[0].content, message)
  assert.equal(assistant.data.draft, null)
  saveDraft(userId, sessionId, { ...draft, draftId: 'another_draft' })
  let cleared
  wx.showModal = ({ success }) => { cleared = success({ confirm: false }) }
  assistant.clearSession()
  await cleared
  assert.equal((await chat.history(sessionId)).messages.length, 2)
  wx.showModal = ({ success }) => { cleared = success({ confirm: true }) }
  assistant.clearSession()
  await cleared
  await assert.rejects(chat.history(sessionId), { code: 1003 })
  assert.equal(readDraft(userId, sessionId), null)
  assert.equal((await read('/plan/list')).records[0].name, draft.name)
})

test('助手保留原文与来源，复制正文并提供可发送的追问', async () => {
  await login({ phone: '13800000003', password: 'ClassFit@123' })
  const assistant = page('assistant')
  assistant.onShow()
  const question = '训练后怎么拉伸？'
  const answerText = '每个动作缓慢进入拉伸位置。'
  const content = '知识库中找到以下相关资料：' + answerText
  const sources = [{ docId: 'doc_1', title: '训练说明' }]
  assistant.turn = { message: question, text: content, sources, schedules: [] }
  assistant.complete({ sessionId: 'sess_1', messageId: 'msg_reply', suggestions: ['每个动作保持多久？'] })
  const answer = assistant.data.messages[1]
  assert.equal(answer.content, content)
  assert.equal(answer.answerText, answerText)
  assert.equal(answer.fromKnowledge, true)
  assert.deepEqual(answer.sources, sources)
  assert.deepEqual(assistant.data.suggestions, ['每个动作保持多久？', '具体拉伸动作有哪些？'])

  const action = (dataset) => ({ currentTarget: { dataset } })
  const citation = action({ id: answer.messageId })
  assistant.toggleSources(citation)
  assert.equal(assistant.data.sourceMessageId, '')
  assistant.setData({ messages: [
    assistant.data.messages[0], { ...answer, sources: [...sources, { docId: 'doc_2', title: '拉伸参考' }] },
  ] })
  assistant.toggleSources(citation)
  assert.equal(assistant.data.sourceMessageId, answer.messageId)
  assistant.toggleSources(citation)
  assert.equal(assistant.data.sourceMessageId, '')
  let copied
  wx.setClipboardData = ({ data }) => { copied = data }
  assistant.copyAnswer(citation)
  assert.equal(copied, answerText)

  assistant.changeInput({ detail: { value: '　 ' } })
  assert.equal(assistant.data.hasInput, false)
  assistant.changeInput({ detail: { value: ' 每个动作保持多久？ ' } })
  assert.equal(assistant.data.hasInput, true)
  assistant.begin = (text) => text
  assert.equal(assistant.suggest(action({ text: assistant.data.suggestions[0] })), '每个动作保持多久？')
})

test('中断后保留原问题和部分回答，手动重新生成只保留一轮', async () => {
  await login({ phone: '13800000003', password: 'ClassFit@123' })
  const assistant = page('assistant')
  assistant.onShow()
  const prompt = '模拟断线，帮我制定训练计划'
  assistant.setData({ input: prompt })
  await assistant.send()
  await settle(assistant)
  assert.equal(assistant.data.failed, true)
  assert.equal(assistant.data.live.message, prompt)
  assert.match(assistant.data.live.text, /训练目标/)
  await assistant.retry()
  await settle(assistant)
  assert.equal(assistant.data.failed, false)
  assert.equal(assistant.data.messages.length, 2)
  assert.equal((await chat.history(assistant.data.sessionId)).messages.length, 2)
})

test('会话草稿按账号和会话隔离，过期后清理，旧确认事件不能移除新草稿', (t) => {
  const start = Date.now()
  const clock = t.mock.method(Date, 'now', () => start)
  const draft = { draftId: 'draft_current', items: [], expireAt: shanghaiTime(start + 1800000) }
  saveDraft(userId, 'sess_1', draft)
  assert.deepEqual(readDraft(userId, 'sess_1'), draft)
  assert.equal(readDraft('1847362910283746306', 'sess_1'), null)
  assert.equal(readDraft(userId, 'sess_2'), null)
  removeDraft(userId, 'sess_1', 'draft_old')
  assert.deepEqual(readDraft(userId, 'sess_1'), draft)
  clock.mock.mockImplementation(() => start + 1800000)
  assert.equal(readDraft(userId, 'sess_1'), null)
  assert.equal(wx.getStorageSync('classfit.chatDrafts:mock:' + userId), undefined)
})
