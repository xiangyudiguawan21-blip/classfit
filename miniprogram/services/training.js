const { serverNow } = require('./clock')
const { shanghaiTime } = require('./transaction-time')
const { pageUrl } = require('./transaction-page')

const planStatuses = [
  { label: '待执行', tone: 'info' }, { label: '执行中', tone: 'good' },
  { label: '已完成', tone: 'good' }, { label: '已放弃', tone: '' },
]
const bookingStatuses = [
  { label: '待支付', tone: 'warn' }, { label: '已确认', tone: 'info' },
  { label: '已取消', tone: '' }, { label: '已核销', tone: 'good' },
  { label: '未到场', tone: '' }, { label: '退款中', tone: 'warn' },
]
const types = ['瑜伽', '搏击', '舞蹈', '力量', '单车', '普拉提', '其他']
const goals = ['减脂', '增肌', '塑形', '体能']
const today = () => shanghaiTime(serverNow()).slice(0, 10)
const clockLabel = (time) => typeof time === 'string' ? time.slice(11, 16) : ''
const dayLabel = (date) => Number(date.slice(5, 7)) + ' 月 ' + Number(date.slice(8, 10)) + ' 日'

function monthIndex(month) {
  return Number(month.slice(0, 4)) * 12 + Number(month.slice(5, 7)) - 1
}

function shiftMonth(month, offset) {
  return new Date(Date.UTC(Number(month.slice(0, 4)), Number(month.slice(5, 7)) - 1 + offset, 1)).toISOString().slice(0, 7)
}

function planItem(item, outcome) {
  const waitlistId = outcome?.waitlistId || item.waitlistId
  const bookingId = outcome?.bookingId || item.bookingId
  const scheduleId = outcome?.scheduleId || item.scheduleId
  const waiting = Boolean(waitlistId || outcome?.result === 'WAITLIST')
  const label = waiting ? '候补中' : bookingId && item.status === 2 ? '已完成' :
    bookingId ? '已预约' : ['待执行', '已预约', '已完成', '已跳过'][item.status] || '待执行'
  const url = waitlistId ? pageUrl('member/waitlist', { id: waitlistId }) :
    bookingId ? pageUrl('member/reservation', { id: bookingId }) :
      scheduleId ? pageUrl('member/session', { id: scheduleId }) : ''
  return {
    ...item, label, url, tone: waiting ? 'warn' : item.status === 1 || item.status === 2 ? 'good' : '',
    summary: [clockLabel(item.startTime), item.venueName, outcome?.reason || item.note].filter(Boolean).join(' · ') ||
      '第 ' + item.dayIndex + ' 天',
  }
}

module.exports = { planStatuses, bookingStatuses, types, goals, today, clockLabel, dayLabel, monthIndex, shiftMonth, planItem }
