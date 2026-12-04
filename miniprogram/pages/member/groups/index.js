const { listPage, pageUrl } = require('../../../services/transaction-page')
const { createRequest } = require('../../../services/request')

const labels = ['拼团中', '已成团', '拼团失败']
listPage({
  path: (page) => page.scheduleId ? '/group-buy/schedule/' + encodeURIComponent(page.scheduleId) : '/group-buy/my',
  setup({ scheduleId }) { this.scheduleId = scheduleId; this.setData({ forSchedule: Boolean(scheduleId) }) },
  data: { options: ['全部', ...labels], filter: 0, sizes: [2, 3, 4, 5], size: 0, submitting: false, retry: false, actionError: '' },
  query: (page) => ({ status: !page.scheduleId && page.data.filter ? page.data.filter - 1 : undefined }),
  decorate: (row) => ({ ...row, label: labels[row.status] || '拼团中' }),
  methods: {
    pick(event) {
      const field = event.currentTarget.dataset.field
      this.setData({ [field]: Number(event.detail.value) })
      if (field === 'filter') return this.refresh()
    },
    async create() {
      if (!this.scheduleId || this.data.submitting) return
      if (!this.operation) this.operation = createRequest({ path: '/group-buy', method: 'POST',
        data: { scheduleId: this.scheduleId, minMembers: this.data.sizes[this.data.size] } })
      this.setData({ submitting: true, actionError: '' })
      try {
        const result = await this.operation()
        this.operation = null
        this.setData({ retry: false })
        wx.navigateTo({ url: pageUrl('member/group', { id: result.groupBuyId }) })
      } catch (error) {
        const retry = !error.code || error.code === 1208
        if (!retry) this.operation = null
        this.setData({ actionError: error.message, retry })
      } finally { this.setData({ submitting: false }) }
    },
  },
})
