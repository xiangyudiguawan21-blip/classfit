const { requireRole, signOutLocally } = require('../../../services/navigation')
const { openPage, measureTabViewport } = require('../../../services/transaction-page')
const { openBookingOrders } = require('../../../services/booking-state')
const { request } = require('../../../services/request')
const { unreadCount } = require('../../../services/notifications')

Page({
  data: { authorized: false, nickname: '', unread: 0 },
  onLoad: measureTabViewport,
  onResize: measureTabViewport,
  async onShow() {
    const session = requireRole(0)
    this.setData({ authorized: Boolean(session), nickname: session ? session.nickname : '', unread: 0 })
    if (!session) return
    request({ path: '/user/info' }).then((info) => this.setData({ nickname: info.nickname }), () => {})
    try { this.setData({ unread: await unreadCount() }) }
    catch (_) { /* 消息数量失败时仍可打开消息中心。 */ }
  },
  openPage,
  showOrders: openBookingOrders,
  signOut() {
    if (wx.removeTabBarBadge) wx.removeTabBarBadge({ index: 3, fail() {} })
    signOutLocally()
  },
})
