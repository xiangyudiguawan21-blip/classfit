const { request } = require('./request')
const { getSession } = require('./session')
const { pageUrl } = require('./transaction-page')

function updateBadge(total) {
  if (!getSession() || getSession().role !== 0) return
  if (total > 0 && wx.setTabBarBadge) wx.setTabBarBadge({ index: 3, text: total > 99 ? '99+' : String(total), fail() {} })
  if (!total && wx.removeTabBarBadge) wx.removeTabBarBadge({ index: 3, fail() {} })
}

async function unreadCount() {
  const session = getSession()
  const { total } = await request({ path: '/notification/unread-count' })
  if (session !== getSession()) return 0
  updateBadge(total)
  return total
}

function messageLink({ bizType, bizId }) {
  if (!bizId) return ''
  if (bizType === 'booking') return pageUrl('member/reservation', { id: bizId })
  if (bizType === 'waitlist') return pageUrl('member/waitlist', { id: bizId })
  return ''
}

const resultWords = /(预约已取消|预约已确认|预约成功|取消成功|退款成功|退款中|已预约|已确认|已取消|已退款|已转正|已过期|待确认)/

function messageBodyParts(content) {
  return (content || '').split(resultWords)
    .map((text, index) => ({ id: index, text, emphasis: index % 2 === 1 }))
    .filter((part) => part.text)
}

module.exports = { unreadCount, updateBadge, messageLink, messageBodyParts }
