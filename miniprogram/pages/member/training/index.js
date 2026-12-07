const env = require('../../../config/env')
const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { load, openPage, pageUrl, measureTabViewport } = require('../../../services/transaction-page')
const { unreadCount } = require('../../../services/notifications')
const { planStatuses } = require('../../../services/training')

Page({
  data: { authorized: false, loading: false, plans: [], more: false, unread: 0 },
  onLoad: measureTabViewport,
  onResize: measureTabViewport,
  onShow() {
    const authorized = Boolean(requireRole(0))
    this.setData({ authorized, mockDraft: env.USE_MOCK && env.MOCK_TRAINING_SCENARIO === 'draft' })
    if (!authorized) return
    unreadCount().then((unread) => this.setData({ unread }), () => {})
    return this.refresh()
  },
  refresh() { return this.read(1) },
  loadMore() { return this.read(this.page + 1) },
  read(page) {
    return load(this, async () => {
      const result = await request({ path: '/plan/list', query: { page, pageSize: 10 } })
      const rows = result.records.map((row) => ({ ...row, badge: planStatuses[row.status],
        url: pageUrl('member/plan', { id: row.id }) }))
      this.page = page
      this.setData({ plans: page === 1 ? rows : this.data.plans.concat(rows), more: page < result.pages })
    })
  },
  openPage,
  openAssistant() { wx.navigateTo({ url: '/pages/member/assistant/index' }) },
})
