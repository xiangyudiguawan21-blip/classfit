const { listPage } = require('../../../services/transaction-page')
const { createRequest } = require('../../../services/request')

const types = ['全部券种', '满减', '折扣', '次卡立减']
const statuses = ['全部状态', '未使用', '已使用', '已过期']

listPage({
  path: ({ data }) => data.mine ? '/coupon/my' : '/coupon/list',
  data: { mine: false, type: 0, status: 0, types, statuses, receiving: '', retryId: '', actionError: '', notice: '' },
  setup(options) { this.setData({ mine: options.mine === '1' }) },
  query: ({ data }) => ({ type: data.type || undefined, status: data.mine && data.status ? data.status - 1 : undefined }),
  decorate: (row) => ({ ...row, typeLabel: types[row.type], statusLabel: statuses[row.status + 1] }),
  methods: {
    switchList(event) {
      if (this.data.loading || this.data.receiving) return
      this.setData({ mine: event.currentTarget.dataset.mine === 'yes', records: [], more: false, actionError: '', notice: '' })
      return this.refresh()
    },
    filter(event) {
      this.setData({ [event.currentTarget.dataset.field]: Number(event.detail.value) })
      return this.refresh()
    },
    async receive(event) {
      const couponId = event.currentTarget.dataset.id
      const row = this.data.records.find((item) => item.id === couponId)
      if (this.data.mine || this.data.loading || this.data.receiving || !row || (!row.canReceive && this.data.retryId !== couponId)) return
      if (this.operation && this.data.retryId !== couponId) return
      if (!this.operation) this.operation = createRequest({ path: '/coupon/receive', method: 'POST', data: { couponId } })
      this.setData({ receiving: couponId, actionError: '', notice: '' })
      try {
        const coupon = await this.operation()
        this.operation = null
        this.setData({ retryId: '', notice: '已领取「' + coupon.name + '」' })
        await this.refresh()
      } catch (error) {
        const retry = !error.code || error.code === 1208
        if (!retry) this.operation = null
        this.setData({ actionError: error.message, retryId: retry ? couponId : '' })
        if (!retry) await this.refresh()
      } finally { this.setData({ receiving: '' }) }
    },
  },
})
