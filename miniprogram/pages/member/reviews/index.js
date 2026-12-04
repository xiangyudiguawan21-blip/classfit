const { listPage } = require('../../../services/transaction-page')

const statuses = ['全部状态', '待审核', '已发布', '已隐藏']
const ratings = ['全部评分', '1 星', '2 星', '3 星', '4 星', '5 星']

listPage({
  path: ({ data }) => data.mine ? '/review/my' : '/review/list',
  data: { mine: false, filter: 0, sort: 0, hasImage: false, statuses, ratings, sorts: ['时间最新', '评分优先'] },
  setup(options) { this.setData({ mine: !options.courseId && !options.coachId }) },
  query: ({ data, queryOptions }) => data.mine ? { status: data.filter ? data.filter - 1 : undefined } :
    { courseId: queryOptions.courseId, coachId: queryOptions.coachId, rating: data.filter || undefined,
      sortBy: data.sort ? 'rating' : 'latest', hasImage: data.hasImage || undefined },
  decorate: (row) => ({ ...row, stateLabel: statuses[row.status + 1], tagText: (row.tags || []).join(' · ') }),
  methods: {
    filter(event) {
      if (this.data.loading) return
      const { field } = event.currentTarget.dataset
      this.setData({ [field]: field === 'hasImage' ? event.detail.value : Number(event.detail.value) })
      return this.refresh()
    },
  },
})
