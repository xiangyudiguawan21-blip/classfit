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

function latestClassFirst(a, b) {
  return (b.startTime || '').localeCompare(a.startTime || '') ||
    (b.createTime || '').localeCompare(a.createTime || '')
}

module.exports = { timestamp, shanghaiTime, countdown, latestClassFirst }
