const { listPage } = require('../../../services/transaction-page')

const types = ['全部流水', '扣次', '退次', '扣费', '退款', '冻结惩罚', '购卡入账']

listPage({
  path: '/card/deductions',
  data: { types, type: 0, startDate: '', endDate: '' },
  query: ({ data, queryOptions }) => ({ cardId: queryOptions.cardId, type: data.type || undefined,
    startDate: data.startDate, endDate: data.endDate }),
  decorate: (entry) => ({ ...entry, typeLabel: types[entry.type], change: entry.credits > 0 ? '+' + entry.credits : entry.credits }),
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
