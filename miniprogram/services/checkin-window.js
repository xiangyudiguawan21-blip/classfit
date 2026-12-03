const { timestamp } = require('./transaction-time')

const halfHour = 30 * 60000
const day = 24 * 3600000

function windows(startTime) {
  const start = timestamp(startTime)
  return { opens: start - halfHour, regularEnd: start + halfHour, makeupEnd: start + halfHour + day }
}

function checkinType(startTime, now) {
  const { opens, regularEnd, makeupEnd } = windows(startTime)
  if (now >= opens && now <= regularEnd) return 1
  if (now > regularEnd && now <= makeupEnd) return 2
  return 0
}

function scannedCode(text) {
  if (/^[A-Z0-9]{8}$/.test(text)) return text
  const prefix = 'classfit://checkin?'
  if (!text.startsWith(prefix)) return null
  const match = /(?:^|&)code=([A-Z0-9]{8})(?:&|$)/.exec(text.slice(prefix.length))
  return match ? match[1] : null
}

module.exports = { windows, checkinType, scannedCode }
