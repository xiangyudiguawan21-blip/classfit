const types = new Set(['tool_call', 'tool_result', 'answer', 'plan', 'done', 'error'])

function parseFrame(type, data, meta = {}) {
  if (!types.has(type) || !data || typeof data !== 'object' || Array.isArray(data)) return null
  return { type, data, id: meta.id, requestId: meta.requestId }
}

// A request chunk can end in the middle of a UTF-8 character or an SSE line.
function sseParser(emit) {
  let pendingBytes = []
  let pendingText = ''
  let event = '', id
  let lines = []
  function line(value) {
    if (!value) {
      if (lines.length) {
        const frame = parseFrame(event, JSON.parse(lines.join('\n')), { id })
        if (frame) emit(frame)
      }
      event = ''
      id = undefined
      lines = []
      return
    }
    const colon = value.indexOf(':')
    if (colon < 1) return
    const field = value.slice(0, colon)
    const content = value.slice(colon + 1).replace(/^ /, '')
    if (field === 'event') event = content
    if (field === 'id') id = content
    if (field === 'data') lines.push(content)
  }
  function push(chunk, final = false) {
    const bytes = pendingBytes.concat(Array.from(new Uint8Array(chunk)))
    let end = bytes.length
    if (!final && end) {
      let lead = end - 1
      while (lead >= 0 && (bytes[lead] & 0xc0) === 0x80) lead--
      if (lead >= 0 && bytes[lead] >= 0xc0) {
        const length = bytes[lead] < 0xe0 ? 2 : bytes[lead] < 0xf0 ? 3 : 4
        if (end - lead < length) end = lead
      }
    }
    pendingBytes = bytes.slice(end)
    pendingText += decodeURIComponent(bytes.slice(0, end).map((byte) => '%' + byte.toString(16).padStart(2, '0')).join(''))
    let newline
    while ((newline = pendingText.search(/[\r\n]/)) !== -1) {
      if (!final && pendingText[newline] === '\r' && newline === pendingText.length - 1) break
      line(pendingText.slice(0, newline))
      const width = pendingText.slice(newline, newline + 2) === '\r\n' ? 2 : 1
      pendingText = pendingText.slice(newline + width)
    }
  }
  return { push, finish: () => push(new ArrayBuffer(0), true) }
}

function mergeMessages(first, second) {
  const rows = new Map()
  for (const row of first.concat(second)) {
    if (row.messageId) rows.set(row.messageId, { ...rows.get(row.messageId), ...row })
  }
  return Array.from(rows.values())
}

module.exports = { parseFrame, sseParser, mergeMessages }
