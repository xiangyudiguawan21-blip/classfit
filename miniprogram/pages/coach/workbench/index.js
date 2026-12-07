const { signOutLocally } = require('../../../services/navigation')
const { serverNow } = require('../../../services/clock')
const { checkinType } = require('../../../services/checkin-window')
const { shanghaiTime, timestamp } = require('../../../services/transaction-time')
const { pageUrl, listPage } = require('../../../services/transaction-page')

listPage({
  role: 1,
  path: '/coach/schedule/today',
  data: { date: '', todayDate: '' },
  setup() { this.setData({ todayDate: shanghaiTime(serverNow()).slice(0, 10) }) },
  query: (page) => ({ date: page.data.date }),
  decorate(row) {
    const now = serverNow()
    const mode = row.status === 4 ? 0 : checkinType(row.startTime, now)
    return {
      ...row, mode,
      timeLabel: [row.startTime, row.endTime].filter(Boolean).map((time) => time.slice(11, 16)).join('–'),
      windowLabel: row.status === 4 ? '已取消' : mode === 1 ? '核销时段内' : mode === 2 ? '可补核销' :
        now < timestamp(row.startTime) ? '待开课' : '核销已关闭',
      studentsUrl: pageUrl('coach/students', { id: row.scheduleId }),
    }
  },
  methods: {
    chooseDate(event) {
      if (this.data.loading) return
      this.setData({ date: event.detail.value, records: [], more: false })
      return this.refresh()
    },
    today() {
      if (this.data.loading) return
      this.setData({ date: '', todayDate: shanghaiTime(serverNow()).slice(0, 10), records: [], more: false })
      return this.refresh()
    },
    signOut: signOutLocally,
  },
})
