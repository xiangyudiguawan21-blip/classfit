const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { load, openPage } = require('../../../services/transaction-page')
const { storedCardOrder, openPayment } = require('../../../services/booking-state')

Page({
  data: { loading: false, error: '', card: null },
  onLoad({ id }) { this.id = id },
  onShow() { if (requireRole(0)) return this.refresh() },
  refresh() {
    return load(this, async () => {
      const card = await request({ path: '/card/' + encodeURIComponent(this.id) })
      this.setData({ card, status: ['未生效', '可用', '已用完', '已过期', '已退款'][card.status],
        canResume: card.status === 0 && Boolean(storedCardOrder(card.id)) })
    })
  },
  resume() {
    const orderNo = storedCardOrder(this.id)
    if (this.data.canResume && orderNo) openPayment(orderNo)
  },
  openPage,
})
