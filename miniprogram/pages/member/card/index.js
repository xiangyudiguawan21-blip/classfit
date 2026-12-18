const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { load, openPage, pageUrl } = require('../../../services/transaction-page')
const { storedCardOrder, syncCardPayment, openPayment } = require('../../../services/booking-state')

const { displayCard, displayDeduction } = require('../../../services/asset-display')

Page({
  data: { loading: false, error: '', card: null },
  onLoad({ id }) { this.id = id },
  onShow() { if (requireRole(0)) return this.refresh() },
  refresh() {
    return load(this, async () => {
      const card = await request({ path: '/card/' + encodeURIComponent(this.id) })
      const orderNo = syncCardPayment(card)
      this.setData({ card: { ...displayCard(card), recentDeductions: (card.recentDeductions || []).map(displayDeduction) },
        canResume: card.status === 0 && Boolean(orderNo) })
    })
  },
  resume() {
    const orderNo = storedCardOrder(this.id)
    if (this.data.canResume && orderNo) openPayment(orderNo)
  },
  book() { wx.switchTab({ url: '/pages/member/booking/index' }) },
  backToCards() {
    const pages = getCurrentPages()
    if (pages[pages.length - 2]?.route === 'pages/member/cards/index') wx.navigateBack()
    else wx.redirectTo({ url: pageUrl('member/cards', {}) })
  },
  openPage,
})
