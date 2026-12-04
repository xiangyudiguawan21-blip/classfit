const { listPage } = require('../../../services/transaction-page')

listPage({
  path: '/coach/course/page', role: 1,
  data: { keyword: '', audit: 0, listing: 0,
    auditOptions: ['全部审核状态', '草稿', '待审核', '已通过', '已驳回'],
    listingOptions: ['全部上架状态', '下架', '上架'] },
  query: ({ data }) => ({ keyword: data.keyword.trim(), auditStatus: data.audit ? data.audit - 1 : undefined,
    status: data.listing ? data.listing - 1 : undefined }),
  decorate: (row) => ({ ...row, auditLabel: ['草稿', '待审核', '已通过', '已驳回'][row.auditStatus] }),
  methods: {
    keyword(event) { this.setData({ keyword: event.detail.value }) },
    filter(event) {
      this.setData({ [event.currentTarget.dataset.field]: Number(event.detail.value) })
      return this.refresh()
    },
  },
})
