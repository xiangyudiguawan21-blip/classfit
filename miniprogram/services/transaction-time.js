function timestamp(value) {
  if (!value) return NaN
  return Date.parse(value.replace(' ', 'T') + '+08:00')
}

function shanghaiTime(value) {
  return new Date(value + 8 * 3600000).toISOString().slice(0, 19).replace('T', ' ')
}

function countdown(deadline, now) {
  const seconds = Math.max(0, Math.ceil((timestamp(deadline) - now) / 1000))
  if (!seconds) return ''
  return [Math.floor(seconds / 3600), Math.floor(seconds / 60) % 60, seconds % 60]
    .map((part) => String(part).padStart(2, '0')).join(':')
}

function validDeadline(value) {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/.test(value)) return ''
  const time = timestamp(value)
  return Number.isFinite(time) && shanghaiTime(time) === value ? value : ''
}

const day = 86400000

function weekDates(now) {
  const today = new Date(now + 8 * 3600000).getUTCDay()
  return Array.from({ length: 7 }, (_, index) => {
    const date = shanghaiTime(now + (index - (today + 6) % 7) * day).slice(0, 10)
    return { date, weekday: '一二三四五六日'[index], day: date.slice(-2) }
  })
}

function latestClassFirst(a, b) {
  return (b.startTime || '').localeCompare(a.startTime || '') ||
    (b.createTime || '').localeCompare(a.createTime || '')
}

module.exports = { timestamp, shanghaiTime, countdown, validDeadline, weekDates, latestClassFirst }
