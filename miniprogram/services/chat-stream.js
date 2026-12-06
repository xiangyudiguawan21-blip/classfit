const env = require('../config/env')
const { getSession } = require('./session')
const { request, getDeviceId, recoverStreamSession } = require('./request')
const { parseFrame, sseParser } = require('./chat-events')

function sessions(page = 1, pageSize = 20) {
  return request({ path: '/chat/sessions', query: { page, pageSize } })
}

function history(sessionId, beforeMessageId) {
  return request({ path: '/chat/history', query: { sessionId, beforeMessageId, limit: 20 } })
}

function socket(sessionId, scope) {
  return sessions(1, 1).then(({ wsTicket }) => {
    const owner = getSession()
    if (!scope.active || owner?.userId !== scope.userId || !wsTicket ||
        !/^wss?:\/\/[^/?#\s]+\/ws\/chat$/.test(env.WS_URL)) throw new Error('WebSocket 暂不可用')
    return new Promise((resolve, reject) => {
      let task, heartbeat, lastPong, handler, replyTimer
      let connected = false
      let closed = false
      const timer = setTimeout(() => close(), 4500)
      function close() {
        if (closed) return
        closed = true
        clearTimeout(timer)
        clearInterval(heartbeat)
        clearTimeout(replyTimer)
        if (task) task.close({ fail() {} })
        if (!connected) reject(new Error('WebSocket 连接失败'))
        if (handler) handler()
      }
      scope.cancel = close
      try {
        task = wx.connectSocket({
          url: env.WS_URL + '?ticket=' + encodeURIComponent(wsTicket) +
            (sessionId ? '&sessionId=' + encodeURIComponent(sessionId) : ''),
          header: { Authorization: 'Bearer ' + owner.token },
          fail: close,
        })
        task.onError(close)
        task.onClose(close)
        task.onOpen(() => {
          if (closed) return
          connected = true
          clearTimeout(timer)
          lastPong = Date.now()
          heartbeat = setInterval(() => {
            if (Date.now() - lastPong >= 30000) return close()
            task.send({ data: JSON.stringify({ type: 'ping' }), fail: close })
          }, 15000)
          resolve({
            send(payload, requestId, emit, interrupted) {
              if (closed) return interrupted()
              handler = interrupted
              replyTimer = setTimeout(close, 90000)
              task.onMessage(({ data }) => {
                if (closed || typeof data !== 'string') return
                for (const line of data.split(/\r?\n/)) {
                  if (!line.trim()) continue
                  let frame
                  try { frame = JSON.parse(line) } catch { return close() }
                  if (!frame || typeof frame !== 'object') continue
                  if (frame.type === 'pong') lastPong = Date.now()
                  const event = parseFrame(frame.type, frame.data, frame)
                  const connectionError = event?.type === 'error' && frame.requestId == null
                  if (event && (frame.requestId === requestId || connectionError)) emit(event)
                }
              })
              task.send({ data: JSON.stringify({ type: 'chat', ...payload, requestId }), fail: close })
            },
            close,
          })
        })
      } catch { close() }
    })
  })
}

function streamSse(payload, scope, emit, interrupted, canRecover = true) {
  const owner = getSession()
  if (!scope.active || owner?.userId !== scope.userId) return
  let receivedChunks = false
  let delivered = false
  let stopped = false
  const parser = sseParser((event) => {
    delivered = true
    if (!stopped && scope.active) emit(event)
  })
  function stop(detail) {
    if (stopped) return
    stopped = true
    if (scope.active) interrupted(detail)
  }
  try {
    const task = wx.request({
      url: env.BASE_URL.replace(/\/+$/, '') + '/chat', method: 'POST', data: payload,
      enableChunked: true, responseType: 'arraybuffer', timeout: 90000,
      header: { Authorization: 'Bearer ' + owner.token, 'X-Device-Id': getDeviceId(),
        Accept: 'text/event-stream', 'Content-Type': 'application/json' },
      async success(response) {
        if (!scope.active || stopped) return
        try {
          const contentType = Object.entries(response.header || {})
            .find(([key]) => key.toLowerCase() === 'content-type')?.[1] || ''
          if (!delivered && response.statusCode === 200 && /application\/json/i.test(contentType)) {
            const bytes = Array.from(new Uint8Array(response.data))
            const body = JSON.parse(decodeURIComponent(bytes.map((byte) => '%' + byte.toString(16).padStart(2, '0')).join('')))
            if (body.code === 1001 && canRecover && await recoverStreamSession(owner)) {
              if (scope.active) streamSse(payload, scope, emit, interrupted, false)
              return
            }
            if (scope.active) emit({ type: 'error', data: { code: body.code, message: body.msg } })
          } else if (!receivedChunks && response.statusCode === 200 && response.data) {
            parser.push(response.data)
          }
          parser.finish()
          stop()
        } catch { stop() }
      },
      fail: () => stop(),
    })
    scope.cancel = () => { stopped = true; task.abort() }
    task.onChunkReceived?.(({ data }) => {
      if (stopped || !scope.active) return
      receivedChunks = true
      try { parser.push(data) } catch { stop(); task.abort() }
    })
  } catch { stop() }
}

async function recoverHistory(sessionId, scope, delays = [1000, 2000, 4000]) {
  for (const delay of delays) {
    await new Promise((resolve) => setTimeout(resolve, delay))
    if (!scope.active) return null
    let link
    try {
      link = await socket(sessionId, scope)
      const result = sessionId ? await history(sessionId) : null
      if (scope.active) return result
    } catch {
      // A fresh one-use ticket is fetched on the next attempt.
    } finally {
      link?.close()
    }
  }
  return null
}

async function startChat(payload, requestId, scope, emit, interrupted) {
  if (env.USE_MOCK) {
    scope.cancel = require('../mock/chat').start(scope.userId, payload, emit, interrupted)
    return
  }
  let link
  if (/^wss?:\/\/[^/?#\s]+\/ws\/chat$/.test(env.WS_URL)) {
    for (let attempt = 0; attempt < 2 && scope.active && !link; attempt++) {
      try { link = await socket(payload.sessionId, scope) } catch (error) {
        if (error.code === 1001 || error.code === 1002) return interrupted(error.message)
      }
    }
  }
  if (!scope.active) return
  if (link) {
    link.send(payload, requestId, emit, () => interrupted(null, 'ws'))
  } else if (/^https?:\/\/[^/?#\s]+\/?$/.test(env.BASE_URL)) {
    streamSse(payload, scope, emit, () => interrupted(null, 'sse'))
  } else {
    interrupted('请先配置后端连接地址')
  }
}

module.exports = { startChat, sessions, history, recoverHistory }
