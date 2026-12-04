const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { serverNow } = require('../../../services/clock')
const { countdown } = require('../../../services/transaction-time')
const { load, openPage } = require('../../../services/transaction-page')
const { unreadCount } = require('../../../services/notifications')

Page({
  data: { authorized: false, nickname: '', upcoming: [], loading: false, error: '' },
  onShow() {
    const session = requireRole(0)
    this.setData({ authorized: Boolean(session), nickname: session ? session.nickname : '' })
    if (!session) return
    unreadCount().catch(() => {})
    this.timer = setInterval(() => this.tick(), 1000)
    return this.refresh()
  },
  onHide() { clearInterval(this.timer) },
  onUnload() { this.onHide() },
  refresh() {
    return load(this, async () => {
      const { list } = await request({ path: '/schedule/onsale', query: { limit: 10 } })
      this.upcoming = list
      this.tick()
    })
  },
  tick() {
    const now = serverNow()
    this.setData({ upcoming: (this.upcoming || []).map((row) => ({ ...row, remaining: countdown(row.saleTime, now) })) })
  },
  openPage,
})
