const env = require('../../../config/env')
const { listPage, pageUrl, measureTabViewport } = require('../../../services/transaction-page')
const { bookingStatuses, openBookingOrders, waitlistStatusLabel } = require('../../../services/booking-state')
const { requireRole } = require('../../../services/navigation')
const { unreadCount } = require('../../../services/notifications')
const { serverNow } = require('../../../services/clock')
const { shanghaiTime, latestOperationFirst } = require('../../../services/transaction-time')
const { request } = require('../../../services/request')
const { getSession } = require('../../../services/session')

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
    return { ...base, statusLabel: waitlistStatusLabel(row),
      tone: converted ? 'good' : row.status === 0 || row.status === 1 ? 'warn' : '',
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
  data: { filters, filter: 0, sections, section: 0, unread: 0 },
  setup: measureTabViewport,
  query: (page) => ({ status: page.data.section === 0 && page.data.filter ? page.data.filter - 1 : undefined }),
  async prepare(rows, page) {
    if (page.data.section !== 2) return rows
    const userId = getSession()?.userId
    const result = []
    for (let start = 0; start < rows.length; start += 8) {
      if (getSession()?.userId !== userId) return []
      const batch = await Promise.all(rows.slice(start, start + 8).map(async (row) => {
        if (row.joinedAt) return row
        try {
          const id = encodeURIComponent(row.groupBuyId || row.id)
          const detail = await request({ path: '/group-buy/' + id })
          const member = detail.members.find((item) => item.userId === userId)
          return { ...row, joinedAt: member?.joinedAt }
        } catch (_) {
          return row
        }
      }))
      result.push(...batch)
    }
    return result
  },
  decorate: (row, page) => record(row, page.data.section),
  compare: latestOperationFirst,
  methods: {
    onResize: measureTabViewport,
    async onShow() {
      const authorized = Boolean(requireRole(0))
      this.setData({ authorized, unread: 0 })
      if (!authorized) return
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
      const filter = Number(event.detail.value)
      if (this.data.loading || !filters[filter] || filter === this.data.filter) return
      this.setData({ filter, records: [], more: false })
      return this.refresh()
    },
    openOrders: openBookingOrders,
    photoFailed(event) {
      const { id, source } = event.currentTarget.dataset
      const index = this.data.records.findIndex((row) => row.id === id && row.photo === source)
      if (index >= 0) this.setData({ ['records[' + index + '].photo']: '' })
    },
    browse() { wx.switchTab({ url: '/pages/member/booking/index' }) },
  },
})
