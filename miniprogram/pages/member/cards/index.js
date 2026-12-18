const { listPage, pageUrl } = require('../../../services/transaction-page')
const { createRequest } = require('../../../services/request')
const { cacheDeadline, cacheCardOrder, syncCardPayment, openPayment } = require('../../../services/booking-state')

const { cardStatuses, displayCard, money } = require('../../../services/asset-display')

const products = [
  { type: 1, title: '团课次卡', label: '按次扣减', description: '可选 10 次、20 次或 50 次' },
  { type: 2, title: '月卡', label: '不限次', description: '支付生效后 1 个月内使用' },
  { type: 3, title: '年卡', label: '不限次', description: '支付生效后 1 年内使用' },
]
const quantities = ['10 次', '20 次', '50 次']

listPage({
  path: '/card/list',
  data: { filters: ['全部状态', ...cardStatuses], filter: 0, products, quantities, type: 1, quantity: 0,
    buying: false, retrying: false, purchaseError: '', purchase: null },
  query: ({ data }) => ({ status: data.filter ? data.filter - 1 : undefined }),
  decorate(card) {
    syncCardPayment(card)
    return displayCard(card)
  },
  methods: {
    choose(event) {
      const { field } = event.currentTarget.dataset
      if (field !== 'filter' && (this.data.buying || this.operation)) return
      this.setData({ [field]: Number(event.detail.value) })
      if (field === 'filter') return this.refresh()
    },
    async buy(event) {
      if (!this.data.authorized || this.data.buying || this.data.purchase) return
      const type = this.operation ? this.data.type : event?.currentTarget.dataset.type || this.data.type
      if (!this.operation) this.operation = createRequest({ path: '/card/purchase', method: 'POST',
        data: { type, ...(type === 1 ? { credits: [10, 20, 50][this.data.quantity] } : {}), channel: 1 } })
      this.setData({ type, buying: true, purchaseError: '' })
      try {
        const result = await this.operation()
        this.operation = null
        this.setData({ purchase: { ...result, amountLabel: money(result.amount) }, retrying: false })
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
