const { listPage, courseDisplay } = require('../../../services/transaction-page')

listPage({
  path: '/coach/course/page', role: 1,
  data: { keyword: '', audit: 0, listing: 0,
    auditOptions: ['全部审核状态', '草稿', '待审核', '已通过', '已驳回'],
    listingOptions: ['全部上架状态', '下架', '上架'] },
  query: ({ data }) => ({ keyword: data.keyword.trim(), auditStatus: data.audit ? data.audit - 1 : undefined,
    status: data.listing ? data.listing - 1 : undefined }),
  decorate: (row) => ({ ...row, typeLabel: row.type ? courseDisplay(row).badge : '', auditLabel: ['草稿', '待审核', '已通过', '已驳回'][row.auditStatus] }),
  methods: {
    backToTeaching() {
      if (getCurrentPages().slice(-2, -1)[0]?.route === 'pages/coach/workbench/index') wx.navigateBack()
      else wx.redirectTo({ url: '/pages/coach/workbench/index' })
    },
    keyword(event) { this.setData({ keyword: event.detail.value }) },
    filter(event) {
      this.setData({ [event.currentTarget.dataset.field]: Number(event.detail.value) })
      return this.refresh()
    },
  },
})
