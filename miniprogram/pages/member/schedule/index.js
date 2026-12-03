const { listPage } = require('../../../services/transaction-page')
const labels = ['未开售', '可约', '已约满', '已结束', '已取消']

listPage({
  path: '/schedule/list',
  data: { date: '' },
  query: (page) => ({
    venueId: page.queryOptions.venueId, courseId: page.queryOptions.courseId, date: page.data.date,
  }),
  decorate: (row) => ({ ...row, statusLabel: labels[row.status] }),
  methods: {
    chooseDate(event) {
      if (this.data.loading) return
      this.setData({ date: event.detail.value, records: [], more: false })
      return this.refresh()
    },
    clearDate() { return this.chooseDate({ detail: { value: '' } }) },
  },
})
