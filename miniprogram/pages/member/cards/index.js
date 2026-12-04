const { listPage, pageUrl } = require('../../../services/transaction-page')
const { createRequest } = require('../../../services/request')
const { cacheDeadline, cacheCardOrder, openPayment } = require('../../../services/booking-state')

const statuses = ['未生效', '可用', '已用完', '已过期', '已退款']
const types = ['次卡', '月卡', '年卡']
const quantities = ['10 次', '20 次', '50 次']

listPage({
  path: '/card/list',
  data: { filters: ['全部状态', ...statuses], filter: 0, types, quantities, type: 0, quantity: 0,
    buying: false, retrying: false, purchaseError: '', purchase: null },
  query: ({ data }) => ({ status: data.filter ? data.filter - 1 : undefined }),
  decorate: (card) => ({ ...card, statusLabel: statuses[card.status], typeLabel: types[card.type - 1] }),
  methods: {
    choose(event) {
      const { field } = event.currentTarget.dataset
      if (field !== 'filter' && (this.data.buying || this.operation)) return
      this.setData({ [field]: Number(event.detail.value) })
      if (field === 'filter') return this.refresh()
    },
    async buy() {
      if (!this.data.authorized || this.data.buying || this.data.purchase) return
      const type = this.data.type + 1
      if (!this.operation) this.operation = createRequest({ path: '/card/purchase', method: 'POST',
        data: { type, ...(type === 1 ? { credits: [10, 20, 50][this.data.quantity] } : {}), channel: 1 } })
      this.setData({ buying: true, purchaseError: '' })
      try {
        const result = await this.operation()
        this.operation = null
        this.setData({ purchase: result, retrying: false })
        if (result.needPay) {
          cacheDeadline(result.paymentOrderNo, result.payExpireTime)
          cacheCardOrder(result.cardId, result.paymentOrderNo)
        }
        await this.refresh()
      } catch (error) {
        const retrying = !error.code || error.code === 1208
        if (!retrying) this.operation = null
        this.setData({ retrying, purchaseError: error.message })
      } finally { this.setData({ buying: false }) }
    },
    viewPurchase() {
      const purchase = this.data.purchase
      if (!purchase) return
      if (purchase.needPay) openPayment(purchase.paymentOrderNo)
      else wx.navigateTo({ url: pageUrl('member/card', { id: purchase.cardId }) })
    },
    resetPurchase() { this.setData({ purchase: null, purchaseError: '' }) },
  },
})
