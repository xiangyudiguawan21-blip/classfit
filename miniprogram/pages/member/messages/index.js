const env = require('../../../config/env')
const { listPage, findWaitlistRecord } = require('../../../services/transaction-page')
const { request } = require('../../../services/request')
const { subscribe } = require('../../../services/subscriptions')
const { unreadCount, updateBadge, messageLink } = require('../../../services/notifications')
const { serverNow } = require('../../../services/clock')
const { shanghaiTime, timestamp, validDeadline } = require('../../../services/transaction-time')

const categories = [
  { label: '全部' },
  { label: '预约提醒', type: '1,2,3,5,6' },
  { label: '系统通知', type: 4 },
]
const messageTypes = {
  1: { label: '开课提醒', icon: 'bell-dark.svg', tone: 'booking' },
  2: { label: '候补提醒', icon: 'clock-white.svg', tone: 'waitlist' },
  3: { label: '取消结果', icon: 'order-dark.svg', tone: 'booking' },
  4: { label: '系统通知', icon: 'bell-dark.svg', tone: 'system' },
  5: { label: '预约结果', icon: 'tab-booking-default.png', tone: 'booking' },
  6: { label: '退款结果', icon: 'card-dark.svg', tone: 'refund' },
}
const links = { booking: '查看预约', waitlist: '查看候补', refund: '查看退款记录' }
const templateGroups = {
  waitlist: ['WAITLIST_CALL'], booking: ['CLASS_REMIND', 'BOOKING_RESULT', 'REFUND_RESULT'], system: ['SYSTEM_NOTICE'],
}

function timeLabel(value) {
  const createdAt = validDeadline(value)
  if (!createdAt) return value || ''
  const now = serverNow()
  const elapsed = now - timestamp(createdAt)
  if (elapsed >= 0 && elapsed < 60000) return '刚刚'
  if (elapsed >= 0 && elapsed < 3600000) return Math.floor(elapsed / 60000) + ' 分钟前'
  if (elapsed >= 0 && elapsed < 86400000) return Math.floor(elapsed / 3600000) + ' 小时前'
  if (createdAt.slice(0, 10) === shanghaiTime(now - 86400000).slice(0, 10)) return '昨天 ' + createdAt.slice(11, 16)
  return createdAt.slice(0, 16)
}

listPage({
  path: '/notification/list',
  data: { categories, category: 0, read: 0, readOptions: ['全部', '未读', '已读'], total: null,
    actionError: '', targetError: '', notice: '', acting: false, opening: false, mock: env.USE_MOCK, settings: false },
  query: ({ data }) => ({ type: categories[data.category].type, isRead: data.read ? data.read === 2 : undefined }),
  decorate: (row) => ({ ...row, time: timeLabel(row.createTime), link: links[row.bizType] || '',
    kind: messageTypes[row.type] || messageTypes[4] }),
  methods: {
    async refresh() {
      await this.fetchPage(1)
      try { this.setData({ total: await unreadCount() }) }
      catch (error) { this.setData({ actionError: error.message }) }
    },
    filter(event) {
      if (this.data.loading || this.data.acting || this.data.opening) return
      const { field, index } = event.currentTarget.dataset
      const value = Number(index)
      if (value === this.data[field]) return
      this.setData({ [field]: value, records: [], more: false, targetError: '', actionError: '' })
      return this.refresh()
    },
    async readMessage(event) {
      if (this.data.loading || this.data.acting || this.data.opening) return
      const row = this.data.records.find(({ id }) => id === event.currentTarget.dataset.id)
      if (row && !row.isRead) await this.mark({ ids: [row.id] })
    },
    async openRelated(event) {
      if (this.data.loading || this.data.acting || this.data.opening) return
      const row = this.data.records.find(({ id }) => id === event.currentTarget.dataset.id)
      if (!row) return
      this.setData({ opening: true, targetError: '' })
      try {
        if (!row.isRead) await this.mark({ ids: [row.id] })
        if (row.bizType === 'refund') {
          wx.switchTab({ url: '/pages/member/reservations/index', fail: () => this.targetUnavailable() })
          return
        }
        const url = messageLink(row)
        if (!url || (row.bizType === 'waitlist' && !await findWaitlistRecord(row.bizId))) {
          this.targetUnavailable()
          return
        }
        if (row.bizType === 'booking') await request({ path: '/booking/' + encodeURIComponent(row.bizId) })
        wx.navigateTo({ url, fail: () => this.targetUnavailable() })
      } catch (error) {
        if ([1002, 1003, 1209, 1302].includes(error.code)) this.targetUnavailable()
        else this.setData({ targetError: '暂时无法打开相关记录，请稍后重试。' })
      } finally {
        this.setData({ opening: false })
      }
    },
    targetUnavailable() { this.setData({ targetError: '该消息关联的记录已不可查看。' }) },
    markAll() {
      if (this.data.opening || !this.data.total) return
      return this.mark({ all: true })
    },
    async mark(data) {
      if (this.data.acting || this.data.loading) return
      this.setData({ acting: true, actionError: '' })
      try {
        const result = await request({ path: '/notification/read', method: 'PUT', data })
        updateBadge(result.unreadCount)
        this.setData({ total: result.unreadCount })
        await this.fetchPage(1)
      } catch (error) { this.setData({ actionError: error.message }) }
      finally { this.setData({ acting: false }) }
    },
    toggleSettings() { this.setData({ settings: !this.data.settings }) },
    async authorize(event) {
      if (this.data.acting || this.data.opening) return
      const group = event.currentTarget.dataset.group
      if (!templateGroups[group]) return
      this.setData({ acting: true, actionError: '', notice: '' })
      try {
        const result = await subscribe(templateGroups[group], group === 'waitlist' ? 'waitlist' : 'booking')
        this.setData({ notice: '已授权 ' + result.subscribed.length + ' 项，未授权 ' + result.rejected.length + ' 项。' })
      } catch (error) { this.setData({ actionError: error.message }) }
      finally { this.setData({ acting: false }) }
    },
  },
})
