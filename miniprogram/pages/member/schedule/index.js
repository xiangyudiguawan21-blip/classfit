const { request } = require('../../../services/request')
const { serverNow } = require('../../../services/clock')
const { timestamp, weekDates } = require('../../../services/transaction-time')
const { listPage, courseDisplay, scheduleDisplay } = require('../../../services/transaction-page')

listPage({
  path: '/schedule/list',
  data: { date: '', dates: [] },
  setup() {
    this.covers = new Map()
    this.setData({ dates: weekDates(serverNow()) })
  },
  query: ({ queryOptions, data }) => ({
    venueId: queryOptions.venueId, courseId: queryOptions.courseId, date: data.date || undefined,
  }),
  async prepare(rows, page) {
    return Promise.all(rows.map(async (row) => ({ ...row, photo: await page.coverFor(row.courseId || page.queryOptions.courseId) })))
  },
  decorate: scheduleDisplay,
  methods: {
    coverFor(id) {
      if (!id) return ''
      if (!this.covers.has(id)) {
        const url = request({ path: '/course/' + encodeURIComponent(id), auth: false })
          .then((course) => courseDisplay(course).photo)
          .catch(() => {
            this.covers.delete(id)
            return ''
          })
        this.covers.set(id, url)
      }
      return this.covers.get(id)
    },
    chooseDate(event) {
      if (this.data.loading) return
      const date = event.detail.value
      if (date === this.data.date) return
      const now = date ? timestamp(date + ' 12:00:00') : serverNow()
      this.setData({ date, dates: weekDates(now), records: [], more: false })
      return this.refresh()
    },
    pickDate(event) { return this.chooseDate({ detail: { value: event.currentTarget.dataset.date } }) },
    clearDate() { return this.chooseDate({ detail: { value: '' } }) },
    photoFailed(event) {
      const { id, source } = event.currentTarget.dataset
      const row = this.data.records.find((record) => record.id === id && record.photo === source)
      if (!row) return
      const courseId = row.courseId || this.queryOptions.courseId
      this.covers.set(courseId, '')
      this.setData({ records: this.data.records.map((record) =>
        (record.courseId || this.queryOptions.courseId) === courseId && record.photo === source ? { ...record, photo: '' } : record) })
    },
  },
})
