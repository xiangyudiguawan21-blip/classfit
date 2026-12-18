const chat = require('../../../services/chat-stream')
const { readDraft, saveDraft, removeDraft } = require('../../../services/chat-drafts')
const { mergeMessages } = require('../../../services/chat-events')
const { requireRole } = require('../../../services/navigation')
const { getSession } = require('../../../services/session')
const { request } = require('../../../services/request')
const { pageUrl } = require('../../../services/transaction-page')
const { uuidV4 } = require('../../../services/uuid')
const { serverNow } = require('../../../services/clock')
const { validDeadline, timestamp } = require('../../../services/transaction-time')

const tools = {
  search_schedules: '正在查询课程…',
  query_fitness_knowledge: '正在查询训练资料…',
  build_plan_draft: '正在整理训练计划…',
}
const starterQuestions = ['搏击和瑜伽课程有什么区别？', '训练后怎么拉伸？', '帮我制定每周三次的减脂训练计划']
const retrievalPrefix = '知识库中找到以下相关资料：'
const failures = {
  1001: '登录已过期，请重新登录',
  1003: '请检查问题内容后重试',
  1202: '发送过于频繁，请稍后再试',
  1208: '当前会话正在生成，请稍后再试',
}

Page({
  data: {
    authorized: false, title: '新会话', sessionId: '', messages: [], draft: null, input: '',
    sessions: [], listOpen: false, sessionMore: false, historyMore: false, sessionLoading: false,
    loading: false, busy: false, failed: false, notice: '', status: '', error: '', suggestions: [],
    live: null, scrollTarget: '', starterQuestions, keyboardHeight: 0,
    sourceMessageId: '', inputFocused: false, hasInput: false,
  },
  onShow() {
    const owner = requireRole(0)
    this.setData({ authorized: Boolean(owner) })
    if (this.owner !== owner?.userId) {
      this.reset()
      this.setData({ sessions: [], sessionMore: false })
    }
    this.owner = owner?.userId
  },
  onUnload() {
    this.cancel()
    this.unloaded = true
  },
  cancel() {
    if (!this.scope) return
    this.scope.active = false
    this.scope.cancel?.()
    this.scope = null
  },
  reset() {
    this.cancel()
    this.turn = null
    this.setData({ sessionId: '', title: '新会话', messages: [], draft: null, historyMore: false,
      input: '', hasInput: false, suggestions: [], sourceMessageId: '', live: null,
      failed: false, busy: false, status: '', notice: '', error: '', listOpen: false })
  },
  newSession() {
    if (!this.data.busy && !this.data.loading) this.reset()
  },
  async clearSession() {
    if (!this.data.sessionId || this.data.busy || this.data.loading) return
    const sessionId = this.data.sessionId
    const owner = this.owner
    wx.showModal({
      title: '清空当前会话',
      content: '聊天记录删除后无法恢复。',
      confirmText: '清空',
      confirmColor: '#a62025',
      success: async ({ confirm }) => {
        if (!confirm || this.unloaded || this.data.sessionId !== sessionId ||
            this.data.busy || this.data.loading || getSession()?.userId !== owner) return
        this.setData({ loading: true, error: '' })
        try {
          await request({ path: '/chat/session/' + encodeURIComponent(sessionId), method: 'DELETE' })
          removeDraft(owner, sessionId)
          if (!this.unloaded && getSession()?.userId === owner) this.reset()
        } catch (error) {
          if (!this.unloaded) this.setData({ error: error.message })
        } finally {
          if (!this.unloaded) this.setData({ loading: false })
        }
      },
    })
  },
  async toggleSessions() {
    const listOpen = !this.data.listOpen
    this.setData({ listOpen, keyboardHeight: 0, inputFocused: false })
    if (listOpen) wx.hideKeyboard?.()
    if (listOpen) return this.fetchSessions(1)
  },
  closeSessions() { this.setData({ listOpen: false }) },
  keyboardChanged({ detail }) {
    this.setData({ keyboardHeight: detail.height || 0, scrollTarget: this.data.scrollTarget === 'latest' ? 'latest-end' : 'latest' })
  },
  reloadSessions() { return this.fetchSessions(1) },
  moreSessions() { return this.fetchSessions(this.sessionPage + 1) },
  async fetchSessions(page) {
    if (this.data.sessionLoading) return
    const owner = this.owner
    this.setData({ sessionLoading: true, error: '' })
    try {
      const result = await chat.sessions(page)
      if (this.unloaded || getSession()?.userId !== owner) return
      const rows = page === 1 ? [] : this.data.sessions
      const sessions = [...new Map(rows.concat(result.records).map((row) => [row.sessionId, {
        ...row, activityLabel: row.lastActiveTime?.slice(0, 16),
      }])).values()]
      this.sessionPage = page
      this.setData({ sessions, sessionMore: page < result.pages })
    } catch (error) {
      if (!this.unloaded) this.setData({ error: error.message })
    } finally {
      if (!this.unloaded) this.setData({ sessionLoading: false })
    }
  },
  async selectSession(event) {
    if (this.data.busy || this.data.loading) return
    const { id, title } = event.currentTarget.dataset
    if (id === this.data.sessionId) return this.setData({ listOpen: false })
    return this.readHistory(id, title)
  },
  older() {
    return this.readHistory(this.data.sessionId, this.data.title, this.data.messages[0]?.messageId)
  },
  async readHistory(id, title, cursor) {
    if (this.data.loading || !id) return
    const owner = this.owner
    this.setData({ loading: true, error: '' })
    try {
      const result = await chat.history(id, cursor)
      if (this.unloaded || getSession()?.userId !== owner) return
      const draft = cursor ? this.data.draft : readDraft(owner, id)
      if (!cursor) this.reset()
      const messages = mergeMessages(result.messages, cursor ? this.data.messages : [])
      this.setData({ sessionId: id, title, draft, historyMore: result.hasMore,
        messages: renderMessages(messages), scrollTarget: cursor ? '' : 'latest',
        suggestions: cursor ? this.data.suggestions : followUps(messages) })
    } catch (error) {
      if (!this.unloaded) this.setData({ error: error.message })
    } finally {
      if (!this.unloaded) this.setData({ loading: false })
    }
  },
  changeInput(event) {
    const input = event.detail.value
    this.setData({ input, hasInput: Boolean(input.trim()) })
  },
  focusInput() { this.setData({ inputFocused: true }) },
  blurInput() { this.setData({ inputFocused: false }) },
  toggleSources({ currentTarget: { dataset: { id } } }) {
    const row = this.data.messages.find((message) => message.messageId === id)
    if (!(row?.sources?.length > 1)) return
    this.setData({ sourceMessageId: this.data.sourceMessageId === id ? '' : id })
  },
  copyAnswer({ currentTarget: { dataset: { id } } }) {
    const row = this.data.messages.find((message) => message.messageId === id && message.role === 'assistant')
    if (row?.answerText) wx.setClipboardData({ data: row.answerText })
  },
  send() { return this.begin(this.data.input.trim()) },
  suggest(event) { return this.begin(event.currentTarget.dataset.text) },
  retry() { if (this.data.failed && this.turn) return this.begin(this.turn.message) },
  begin(message) {
    if (!message || message.length > 2000 || !this.data.authorized || this.data.busy || this.data.loading) return
    const scope = { active: true, userId: this.owner }
    const turn = { message, text: '', sources: [], schedules: [], seen: new Set(),
      anchor: this.data.messages[this.data.messages.length - 1]?.messageId }
    this.turn = turn
    this.scope = scope
    this.setData({ busy: true, failed: false, input: '', hasInput: false, live: { message }, status: '正在生成…',
      notice: '', error: '', suggestions: [], listOpen: false, scrollTarget: '' })
    const payload = { message, ...(this.data.sessionId ? { sessionId: this.data.sessionId } : {}) }
    return chat.startChat(payload, uuidV4(), scope, (event) => this.receive(scope, event),
      (detail, transport) => this.interrupted(scope, detail, transport))
      .catch((error) => this.interrupted(scope, error.message))
  },
  isCurrent(scope) {
    return scope.active && this.scope === scope && !this.unloaded && getSession()?.userId === scope.userId
  },
  receive(scope, { type, data, id }) {
    if (!this.isCurrent(scope)) return
    const turn = this.turn
    if (id != null) {
      const key = type + ':' + id
      if (turn.seen.has(key)) return
      turn.seen.add(key)
    }
    switch (type) {
      case 'tool_call':
        this.setData({ status: tools[data.tool] || '正在查询…' })
        break
      case 'tool_result':
        turn.sources = mergeBy(turn.sources, data.result?.sources, 'docId')
        turn.schedules = mergeBy(turn.schedules, data.result?.items, 'scheduleId')
        this.setData({ status: '正在生成…' })
        break
      case 'answer':
        if (typeof data.delta === 'string') turn.text += data.delta
        this.setData({ live: { message: turn.message, text: turn.text, ...answerView(turn.text) },
          scrollTarget: this.data.scrollTarget === 'latest' ? 'latest-end' : 'latest' })
        break
      case 'plan':
        if (typeof data.draftId === 'string' && validDeadline(data.expireAt) && Array.isArray(data.items) &&
            data.draftId !== this.data.draft?.draftId) {
          turn.draft = data
          saveDraft(this.owner, this.data.sessionId, data)
          this.setData({ draft: data, scrollTarget: 'latest' })
        }
        break
      case 'error':
        this.setData({ notice: failures[data.code] || data.message || '助手暂时无法回答' })
        if (!data.recoverable || failures[data.code]) this.fail()
        break
      case 'done':
        if (typeof data.sessionId !== 'string' || typeof data.messageId !== 'string') return this.fail()
        this.complete(data)
        break
    }
  },
  complete({ sessionId, messageId, suggestions }, recovered) {
    const { message, text, sources, schedules, draft } = this.turn
    if (draft) saveDraft(this.owner, sessionId, draft)
    const messages = recovered || mergeMessages(this.data.messages, [
      { messageId: 'local-' + messageId, role: 'user', content: message },
      { messageId, role: 'assistant', content: text, sources, schedules },
    ])
    this.cancel()
    this.turn = null
    this.setData({ messages: renderMessages(messages), sessionId, title: this.data.sessionId ? this.data.title : message.slice(0, 24),
      draft: draft || this.data.draft, suggestions: followUps(messages, suggestions),
      busy: false, failed: false, status: '', live: null,
      scrollTarget: this.data.scrollTarget === 'latest' ? 'latest-end' : 'latest' })
  },
  async interrupted(scope, detail, transport) {
    if (!this.isCurrent(scope)) return
    const { sessionId } = this.data
    try {
      if (transport) this.setData({ status: '正在恢复连接…' })
      const result = transport === 'ws' ? await chat.recoverHistory(sessionId, scope) :
        transport === 'sse' && sessionId ? await chat.history(sessionId) : null
      if (!this.isCurrent(scope)) return
      const remote = result?.messages || []
      // Recover only a persisted reply after this turn's known history anchor.
      const anchor = remote.findIndex((row) => row.messageId === this.turn.anchor)
      const user = remote[remote.length - 2]
      const answer = remote[remote.length - 1]
      if (anchor >= 0 && anchor < remote.length - 2 && user?.role === 'user' &&
          user.content === this.turn.message && answer?.role === 'assistant') {
        const ids = new Set(remote.map((row) => row.messageId))
        const previous = this.data.messages.filter((row) => !ids.has(row.messageId) &&
          !(row.messageId.startsWith('local-') && ids.has(row.messageId.slice(6))))
        return this.complete({ sessionId, messageId: answer.messageId }, mergeMessages(previous, remote))
      }
    } catch {
      // Keep the original question and partial answer available for explicit regeneration.
    }
    if (this.isCurrent(scope)) {
      if (detail) this.setData({ notice: detail })
      this.fail()
    }
  },
  fail() {
    this.cancel()
    this.setData({ failed: true, busy: false, status: '' })
  },
  preview() {
    const { draft, sessionId } = this.data
    const owner = this.owner
    if (!draft || this.openingDraft || this.data.busy) return
    if (!(serverNow() < timestamp(draft.expireAt))) {
      removeDraft(owner, sessionId, draft.draftId)
      this.setData({ draft: null, notice: '草稿已过期，请重新生成。' })
      return
    }
    this.openingDraft = true
    wx.navigateTo({
      url: pageUrl('member/plan-create', { preview: 'assistant' }),
      events: { draftConfirmed: () => {
        removeDraft(owner, sessionId, draft.draftId)
        if (!this.unloaded && this.data.draft?.draftId === draft.draftId) this.setData({ draft: null })
      } },
      success: ({ eventChannel }) => eventChannel.emit('planDraft', draft),
      complete: () => { this.openingDraft = false },
    })
  },
  book(event) {
    if (!this.data.sessionId || this.data.busy) return
    wx.navigateTo({ url: pageUrl('member/checkout', {
      scheduleId: event.currentTarget.dataset.id, agentSessionId: this.data.sessionId,
    }) })
  },
})

function mergeBy(current, next, field) {
  const rows = Array.isArray(next) ? next.filter((row) => typeof row?.[field] === 'string') : []
  return [...new Map(current.concat(rows).map((row) => [row[field], row])).values()]
}

function answerView(content) {
  const text = typeof content === 'string' ? content : ''
  const fromKnowledge = text.startsWith(retrievalPrefix) && Boolean(text.slice(retrievalPrefix.length).trim())
  return { fromKnowledge, answerText: fromKnowledge ? text.slice(retrievalPrefix.length).trimStart() : text }
}

function renderMessages(messages) {
  return messages.map((row) => row.role === 'assistant' ? { ...row, ...answerView(row.content) } : row)
}

function followUps(messages, supplied) {
  const latest = messages[messages.length - 1]
  if (latest?.role !== 'assistant' || !latest.content?.trim()) return []
  const prompt = messages[messages.length - 2]?.content || ''
  const topic = prompt + latest.content
  let defaults = ['可以给一个简单的例子吗？', '有哪些需要注意的地方？', '初学者可以从哪里开始？']
  if (/拉伸/.test(topic)) defaults = ['具体拉伸动作有哪些？', '每个动作保持多久？', '拉伸时有哪些动作要避免？']
  else if (/计划|草稿/.test(topic)) defaults = ['怎样安排训练和休息？', '每次训练多久比较合适？', '如何循序渐进地增加训练强度？']
  else if (latest.schedules?.length) defaults = ['这些课程适合新手吗？', '上课前需要准备什么？', '有哪些强度较低的课程？']
  const suggestions = Array.isArray(supplied) ? supplied : []
  const unique = [...new Set(suggestions.concat(defaults)
    .filter((item) => typeof item === 'string' && item.trim() && item.trim() !== prompt)
    .map((item) => item.trim()))]
  return unique.slice(0, Math.max(2, Math.min(3, suggestions.length)))
}
