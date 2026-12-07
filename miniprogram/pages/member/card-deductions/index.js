const { listPage } = require('../../../services/transaction-page')

const { deductionTypes: types, displayDeduction } = require('../../../services/asset-display')

listPage({
  path: '/card/deductions',
  data: { types, type: 0, startDate: '', endDate: '' },
  query: ({ data, queryOptions }) => ({ cardId: queryOptions.cardId, type: data.type || undefined,
    startDate: data.startDate || undefined, endDate: data.endDate || undefined }),
  decorate: displayDeduction,
  methods: {
    filter(event) {
      const { field } = event.currentTarget.dataset
      this.setData({ [field]: field === 'type' ? Number(event.detail.value) : event.detail.value })
      if (this.data.startDate && this.data.endDate && this.data.startDate > this.data.endDate) {
        this.setData({ records: [], more: false, error: '起始日期须早于或等于截止日期。' })
        return
      }
      return this.refresh()
    },
    clearDates() { this.setData({ startDate: '', endDate: '' }); return this.refresh() },
  },
})
