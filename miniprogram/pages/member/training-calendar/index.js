const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { openPage, pageUrl } = require('../../../services/transaction-page')
const { today, clockLabel, dayLabel, bookingStatuses, monthIndex, shiftMonth } = require('../../../services/training')

Page({
  data: { authorized: false, loading: false, month: '', days: [], weekdays: ['一', '二', '三', '四', '五', '六', '日'], items: [] },
  onShow() {
    const authorized = Boolean(requireRole(0))
    this.setData({ authorized })
    if (authorized) return this.loadMonth(this.data.month || today().slice(0, 7), this.data.date || today())
  },
  refresh() { return this.loadMonth(this.data.month, this.data.date) },
  shift(event) {
    const month = shiftMonth(this.data.month, Number(event.currentTarget.dataset.offset))
    const date = month === today().slice(0, 7) ? today() : month + '-01'
    return this.loadMonth(month, date)
  },
  async loadMonth(month, date) {
    const offset = monthIndex(month) - monthIndex(today().slice(0, 7))
    if (Math.abs(offset) > 3) return
    const token = {}
    this.query = token
    this.setData({ month, date, dateLabel: dayLabel(date), monthLabel: month.slice(0, 4) + ' 年 ' + Number(month.slice(5)) + ' 月',
      prev: offset > -3, next: offset < 3, loading: true, error: '', stats: null, days: [], items: [] })
    try {
      const [{ days }, stats] = await Promise.all([
        request({ path: '/training/calendar', query: { month } }),
        request({ path: '/training/stats', query: { month } }),
      ])
      if (this.query !== token) return
      const lead = (new Date(month + '-01T00:00:00Z').getUTCDay() + 6) % 7
      const blanks = Array.from({ length: lead }, (_, index) => ({ date: 'blank-' + index, blank: true }))
      const selected = days.find((day) => day.date === this.data.date)
      this.setData({ days: blanks.concat(days.map((day) => ({ ...day, number: Number(day.date.slice(8)) }))), stats })
      await this.showDay(selected, date)
    } catch (error) {
      if (this.query === token) this.setData({ error: error.message })
    } finally {
      if (this.query === token) this.setData({ loading: false })
    }
  },
  displayItems(day) {
    return (day?.items || []).map((item, index) => ({ ...item, key: item.bookingId || 'demo-' + index,
      summary: [[clockLabel(item.startTime), clockLabel(item.endTime)].filter(Boolean).join('–'), item.venueName, item.coachName].filter(Boolean).join(' · '),
      badge: bookingStatuses[item.status],
      url: item.bookingId ? pageUrl('member/reservation', { id: item.bookingId }) : '' }))
  },
  pick(event) {
    const { date } = event.currentTarget.dataset
    const day = this.data.days.find((entry) => entry.date === date && !entry.blank)
    if (day) return this.showDay(day, date)
  },
  async showDay(day, date) {
    const items = this.displayItems(day)
    this.setData({ date, dateLabel: dayLabel(date), items })
    if (!day?.items.some((item) => item.bookingId && !item.endTime)) return
    const query = this.query
    const filled = await Promise.all(day.items.map(async (item) => {
      if (item.endTime || !item.bookingId) return item
      try {
        const { schedule } = await request({ path: '/booking/' + encodeURIComponent(item.bookingId) })
        return { ...item, endTime: schedule?.endTime }
      } catch (_) {
        return item
      }
    }))
    if (this.query === query && this.data.date === date) this.setData({ items: this.displayItems({ items: filled }) })
  },
  openPage(event) { if (event.currentTarget.dataset.url) openPage(event) },
})
