const { listPage } = require('../../../services/transaction-page')
const { request, createRequest } = require('../../../services/request')
const { openBookingWithCoupon } = require('../../../services/booking-state')
const { displayCoupon } = require('../../../services/asset-display')

const types = ['全部券种', '满减', '折扣', '次卡立减']
const inactiveStatuses = ['已用', '已过期']

listPage({
  path: ({ data }) => data.mine ? '/coupon/my' : '/coupon/list',
  data: { tab: 'center', mine: false, type: 0, status: 0, types, inactiveStatuses,
    receiving: '', retryId: '', actionError: '', notice: '', featured: null },
  setup(options) {
    if (options.mine === '1') this.setData({ tab: 'available', mine: true })
  },
  query: ({ data }) => data.mine
    ? { status: data.tab === 'inactive' ? data.status + 1 : 0 }
    : { type: data.type || undefined },
  decorate: displayCoupon,
  methods: {
    async refresh() {
      if (!this.data.authorized || this.data.loading) return
      const pending = this.fetchPage(1)
      if (this.data.tab !== 'available') return pending
      const token = {}
      this.featuredLoad = token
      const offers = request({ path: '/coupon/list' })
        .then(({ records }) => records.find((row) => row.canReceive))
        .catch(() => null)
      const [, offer] = await Promise.all([pending, offers])
      if (this.featuredLoad === token && this.data.tab === 'available' && !this.data.retryId) {
        this.setData({ featured: offer ? displayCoupon(offer) : null })
      }
    },
    switchList(event) {
      if (this.data.loading || this.data.receiving || this.data.retryId) return
      const { tab, mine } = event.currentTarget.dataset
      const next = tab || (mine === 'yes' ? 'available' : 'center')
      if (next === this.data.tab) return
      this.featuredLoad = null
      this.setData({ tab: next, mine: next !== 'center', records: [], more: false, recordTotal: 0, featured: null, actionError: '' })
      return this.refresh()
    },
    filter(event) {
      this.setData({ [event.currentTarget.dataset.field]: Number(event.detail.value), records: [], more: false })
      return this.refresh()
    },
    useCoupon(event) {
      const { id } = event.currentTarget.dataset
      if (this.data.tab === 'available' && this.data.records.some((row) => row.id === id && row.status === 0)) {
        openBookingWithCoupon(id)
      }
    },
    async receive(event) {
      const couponId = event.currentTarget.dataset.id
      const row = this.data.tab === 'available' ? this.data.featured
        : this.data.tab === 'center' ? this.data.records.find((item) => item.id === couponId) : null
      if (this.data.loading || this.data.receiving || !row || row.id !== couponId ||
        (!row.canReceive && this.data.retryId !== couponId)) return
      if (this.operation && this.data.retryId !== couponId) return
      if (!this.operation) this.operation = createRequest({ path: '/coupon/receive', method: 'POST', data: { couponId } })
      this.setData({ receiving: couponId, actionError: '', notice: '' })
      try {
        const coupon = await this.operation()
        this.operation = null
        this.setData({ retryId: '', notice: '已领取「' + coupon.name + '」，可在可使用列表查看' })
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
