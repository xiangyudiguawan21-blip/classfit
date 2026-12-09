const env = require('../../../config/env')
const { listPage } = require('../../../services/transaction-page')
const { request } = require('../../../services/request')
const { subscribe } = require('../../../services/subscriptions')
const { unreadCount, updateBadge, messageLink, messageBodyParts } = require('../../../services/notifications')

const types = ['全部类型', '开课提醒', '候补递补', '取消结果', '系统通知', '预约成功', '退款结果']

listPage({
  path: '/notification/list',
  data: { types, type: 0, read: 0, readOptions: ['全部消息', '仅未读', '仅已读'], total: null,
    actionError: '', notice: '', acting: false, mock: env.USE_MOCK, selected: null },
  query: ({ data }) => ({ type: data.type || undefined, isRead: data.read ? data.read === 2 : undefined }),
  decorate: (row) => ({ ...row, label: types[row.type], bodyParts: messageBodyParts(row.content) }),
  methods: {
    async refresh() {
      await this.fetchPage(1)
      try { this.setData({ total: await unreadCount() }) }
      catch (error) { this.setData({ actionError: error.message }) }
    },
    filter(event) {
      if (this.data.loading || this.data.acting) return
      this.setData({ [event.currentTarget.dataset.field]: Number(event.detail.value), selected: null, actionError: '' })
      return this.refresh()
    },
    async openMessage(event) {
      if (this.data.acting || this.data.loading) return
      const row = this.data.records.find(({ id }) => id === event.currentTarget.dataset.id)
      if (!row) return
      this.setData({ selected: row })
      if (!row.isRead) await this.mark({ ids: [row.id] })
    },
    openRelated() {
      const row = this.data.selected
      if (!row) return
      const url = messageLink(row)
      if (url) wx.navigateTo({ url })
      else if (row.bizType === 'refund') wx.switchTab({ url: '/pages/member/reservations/index' })
    },
    markAll() { return this.mark({ all: true, ...(this.data.type ? { type: this.data.type } : {}) }) },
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
    async authorize(event) {
      if (this.data.acting) return
      const group = event.currentTarget.dataset.group
      const templates = { waitlist: ['WAITLIST_CALL'], booking: ['CLASS_REMIND', 'BOOKING_RESULT', 'REFUND_RESULT'],
        system: ['SYSTEM_NOTICE'] }
      if (!templates[group]) return
      this.setData({ acting: true, actionError: '', notice: '' })
      try {
        const result = await subscribe(templates[group], group === 'waitlist' ? 'waitlist' : 'booking')
        this.setData({ notice: '已授权 ' + result.subscribed.length + ' 项，未授权 ' + result.rejected.length + ' 项。' })
      } catch (error) { this.setData({ actionError: error.message }) }
      finally { this.setData({ acting: false }) }
    },
  },
})
