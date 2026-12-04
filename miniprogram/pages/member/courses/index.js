const { listPage } = require('../../../services/transaction-page')

listPage({
  path: '/course/list',
  setup({ keyword }) { if (keyword) this.setData({ keyword }) },
  data: { keyword: '' },
  query: (page) => ({ keyword: page.data.keyword }),
  methods: {
    search(event) {
      this.setData({ keyword: event.detail.value.keyword.trim(), records: [], more: false })
      return this.refresh()
    },
  },
})
