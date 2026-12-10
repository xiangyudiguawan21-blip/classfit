const { listPage } = require('../../../services/transaction-page')
const { bookingStatuses } = require('../../../services/booking-state')
const { latestOperationFirst } = require('../../../services/transaction-time')

const filters = ['全部', ...bookingStatuses]
listPage({
  path: '/booking/my',
  data: { filters, filter: 0 },
  query: (page) => ({ status: page.data.filter === 0 ? undefined : page.data.filter - 1 }),
  decorate: (row) => ({ ...row, statusLabel: bookingStatuses[row.status] }),
  compare: latestOperationFirst,
  methods: {
    chooseStatus(event) {
      if (this.data.loading) return
      this.setData({ filter: Number(event.detail.value), records: [], more: false })
      return this.refresh()
    },
  },
})
