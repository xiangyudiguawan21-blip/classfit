const { listPage } = require('../../../services/transaction-page')

const statuses = ['全部状态', '待审核', '已公开', '已隐藏']
const tones = ['warn', 'good', '']
const ratings = ['全部评分', '1 星', '2 星', '3 星', '4 星', '5 星']

listPage({
  path: ({ data }) => data.mine ? '/review/my' : '/review/list',
  data: { stars: [1, 2, 3, 4, 5], mine: false, coachOnly: false, filter: 0, sort: 0, hasImage: false, statuses, ratings, sorts: ['时间最新', '评分优先'] },
  setup(options) { this.setData({ mine: !options.courseId && !options.coachId, coachOnly: !options.courseId && Boolean(options.coachId) }) },
  query: ({ data, queryOptions }) => data.mine ? { status: data.filter ? data.filter - 1 : undefined } :
    { courseId: queryOptions.courseId, coachId: queryOptions.coachId, rating: data.filter || undefined,
      sortBy: data.sort ? 'rating' : 'latest', hasImage: data.hasImage || undefined },
  decorate: (row, { data }) => ({
    ...row,
    date: row.createTime?.slice(0, 10),
    context: [!data.mine && row.courseName, !data.coachOnly && row.coachName].filter(Boolean).join(' · '),
    authorAvatar: !data.mine && !row.anonymous ? row.avatarUrl || '' : '',
    stateLabel: statuses[row.status + 1],
    tone: tones[row.status],
  }),
  methods: {
    reservations() { wx.switchTab({ url: '/pages/member/reservations/index' }) },
    previewImages({ currentTarget }) {
      const row = this.data.records.find((item) => item.id === currentTarget.dataset.id)
      if (row?.images?.length) wx.previewImage({ current: currentTarget.dataset.src, urls: row.images })
    },
    avatarFailed({ currentTarget }) {
      const { id, src } = currentTarget.dataset
      const index = this.data.records.findIndex((row) => row.id === id && row.authorAvatar === src)
      if (index >= 0) this.setData({ ['records[' + index + '].authorAvatar']: '' })
    },
    choosePhotos({ currentTarget }) {
      const { withImage } = currentTarget.dataset
      if (withImage !== this.data.hasImage) return this.applyFilters({ hasImage: withImage })
    },
    filter({ currentTarget, detail }) {
      return this.applyFilters({ [currentTarget.dataset.field]: Number(detail.value) })
    },
    clearFilters() { return this.applyFilters({ filter: 0, hasImage: false }) },
    applyFilters(filters) {
      if (this.data.loading) return
      this.setData({ ...filters, records: [], more: false })
      return this.refresh()
    },
  },
})
