const { request } = require('./request')

const SYNC_INTERVAL = 30 * 1000
let offsetMs = 0
let timer
let inFlight

function syncClock() {
  if (!inFlight) {
    const startedAt = Date.now()
    inFlight = request({ path: '/common/time', auth: false }).then((data) => {
      if (!data || !Number.isSafeInteger(data.timestamp) || data.timestamp <= 0) {
        throw new Error('服务端时间戳无效')
      }
      offsetMs = data.timestamp - (startedAt + Date.now()) / 2
      return offsetMs
    }).finally(() => { inFlight = null })
  }
  return inFlight
}

function startClockSync() {
  if (timer !== undefined) return
  const sync = () => syncClock().catch(() => {
    // 保留最近一次成功的偏移，由下一周期继续校准。
  })
  sync()
  timer = setInterval(sync, SYNC_INTERVAL)
}

function stopClockSync() {
  clearInterval(timer)
  timer = undefined
}

function serverNow() {
  return Date.now() + offsetMs
}

module.exports = { syncClock, startClockSync, stopClockSync, serverNow }
