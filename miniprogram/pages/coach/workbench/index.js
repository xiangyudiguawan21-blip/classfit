const { signOutLocally } = require('../../../services/navigation')
const { serverNow } = require('../../../services/clock')
const { shanghaiTime } = require('../../../services/transaction-time')
const { pageUrl, listPage } = require('../../../services/transaction-page')

listPage({
  role: 1,
  path: '/coach/schedule/today',
  data: { date: '' },
  query: (page) => ({ date: page.data.date }),
  decorate: (row) => ({ ...row, studentsUrl: pageUrl('coach/students', { id: row.scheduleId }) }),
  methods: {
    chooseDate(event) {
      if (this.data.loading) return
      this.setData({ date: event.detail.value, records: [], more: false })
      return this.refresh()
    },
    today() { return this.chooseDate({ detail: { value: shanghaiTime(serverNow()).slice(0, 10) } }) },
    signOut: signOutLocally,
  },
})
