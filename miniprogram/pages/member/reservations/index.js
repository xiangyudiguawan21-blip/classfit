const env = require('../../../config/env')
const { listPage, pageUrl } = require('../../../services/transaction-page')
const { bookingStatuses, takeBookingOrders } = require('../../../services/booking-state')
const { requireRole } = require('../../../services/navigation')
const { unreadCount } = require('../../../services/notifications')
const { serverNow } = require('../../../services/clock')
const { shanghaiTime } = require('../../../services/transaction-time')

const filters = ['全部', ...bookingStatuses]
const sections = [
  { label: '预约', path: '/booking/my', empty: '暂无预约记录' },
  { label: '候补', path: '/waitlist/my', empty: '暂无候补记录', url: '/pages/member/waitlist/index' },
  { label: '本人拼团', path: '/group-buy/my', empty: '暂无拼团记录', url: '/pages/member/groups/index' },
]
const bookingTones = ['warn', 'lime', '', 'good', '', 'warn', 'good']
const mockPhotos = { 燃脂搏击: '/assets/account/boxing-reservation.png', 基础瑜伽: '/assets/account/yoga-reservation.png' }

function record(row, section) {
  const today = shanghaiTime(serverNow()).slice(0, 10)
  const start = row.startTime || ''
  const date = start.slice(0, 10) === today ? '今天' : start.slice(0, 10)
  const time = [date, [start.slice(11, 16), row.endTime?.slice(11, 16)].filter(Boolean).join(' – ')].filter(Boolean).join(' ')
  const location = [row.venueName, row.coachName].filter(Boolean).join(' · ')
  const photo = row.coverUrl || (env.USE_MOCK ? mockPhotos[row.courseName] : '') || ''
  const base = { ...row, time, location, photo }
  if (section === 1) {
    const converted = row.convertedBookingId
    return { ...base, statusLabel: converted ? '已转正' : ['候补中', '已递补', '已退出', '已过期'][row.status],
      tone: row.status === 1 ? 'good' : row.status === 0 ? 'warn' : '',
      summary: row.status === 0 && row.position ? '排位第 ' + row.position + ' 位' : '',
      url: converted ? pageUrl('member/reservation', { id: converted }) : pageUrl('member/waitlist', { id: row.id }) }
  }
  if (section === 2) {
    const id = row.groupBuyId || row.id
    return { ...base, id, statusLabel: ['拼团中', '已成团', '拼团失败'][row.status],
      tone: ['warn', 'good', ''][row.status], summary: row.joinedCount + ' / ' + row.minMembers + ' 人',
      url: pageUrl('member/group', { id }), orderUrl: row.bookingId ? pageUrl('member/reservation', { id: row.bookingId }) : '' }
  }
  return { ...base, statusLabel: bookingStatuses[row.status], tone: bookingTones[row.status],
    summary: row.payAmount == null ? '' : '¥' + Number(row.payAmount).toFixed(2),
    url: pageUrl('member/reservation', { id: row.id }) }
}

listPage({
  path: (page) => sections[page.data.section].path,
  data: { filters, filter: 0, sections, section: 0, showOrders: false, unread: 0 },
  query: (page) => ({ status: page.data.section === 0 && page.data.filter ? page.data.filter - 1 : undefined }),
  decorate: (row, page) => record(row, page.data.section),
  methods: {
    async onShow() {
      const authorized = Boolean(requireRole(0))
      this.setData({ authorized, unread: 0 })
      if (!authorized) return
      if (takeBookingOrders()) this.setData({ section: 0, showOrders: true, filter: 0, records: [], more: false })
      unreadCount().then((unread) => this.setData({ unread }), () => {})
      return this.refresh()
    },
    chooseSection(event) {
      const section = Number(event.currentTarget.dataset.section)
      if (this.data.loading || section === this.data.section || !sections[section]) return
      this.setData({ section, records: [], more: false })
      return this.refresh()
    },
    chooseStatus(event) {
      if (this.data.loading) return
      this.setData({ filter: Number(event.detail.value), records: [], more: false })
      return this.refresh()
    },
    openOrders() {
      if (this.data.loading) return
      const showOrders = this.data.section !== 0 || !this.data.showOrders
      const changed = this.data.section !== 0 || (!showOrders && this.data.filter)
      this.setData({ section: 0, showOrders, ...(showOrders ? {} : { filter: 0 }),
        ...(changed ? { records: [], more: false } : {}) })
      if (changed) return this.refresh()
    },
    photoFailed(event) {
      const { id, source } = event.currentTarget.dataset
      const index = this.data.records.findIndex((row) => row.id === id && row.photo === source)
      if (index >= 0) this.setData({ ['records[' + index + '].photo']: '' })
    },
    browse() { wx.switchTab({ url: '/pages/member/booking/index' }) },
  },
})
