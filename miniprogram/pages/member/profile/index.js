const { requireRole, signOutLocally } = require('../../../services/navigation')
const { openPage } = require('../../../services/transaction-page')
const { unreadCount } = require('../../../services/notifications')

Page({
  data: { authorized: false, nickname: '', unread: 0 },
  async onShow() {
    const session = requireRole(0)
    this.setData({ authorized: Boolean(session), nickname: session ? session.nickname : '', unread: 0 })
    if (!session) return
    try { this.setData({ unread: await unreadCount() }) }
    catch (_) { /* 消息数量失败时仍可打开消息中心。 */ }
  },
  openPage,
  signOut() {
    if (wx.removeTabBarBadge) wx.removeTabBarBadge({ index: 3, fail() {} })
    signOutLocally()
  },
})
