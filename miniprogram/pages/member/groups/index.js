const { requireRole } = require('../../../services/navigation')
const { listPage, pageUrl } = require('../../../services/transaction-page')
const { request, createRequest } = require('../../../services/request')
const { serverNow, syncClock } = require('../../../services/clock')
const { countdown, validDeadline } = require('../../../services/transaction-time')
const { groupLabels, groupTones, money, slotLabel, groupPhoto } = require('../../../services/group-display')

const sizes = [2, 3, 4, 5]
listPage({
  path: (page) => page.scheduleId ? '/group-buy/schedule/' + encodeURIComponent(page.scheduleId) : '/group-buy/my',
  setup({ scheduleId }) {
    this.scheduleId = scheduleId
    this.setData({ forSchedule: Boolean(scheduleId) })
  },
  data: { options: ['全部', ...groupLabels], filter: 0, schedule: null, photo: '', summaryError: '',
    submitting: false, retry: false, actionError: '' },
  query: (page) => ({ status: !page.scheduleId && page.data.filter ? page.data.filter - 1 : undefined }),
  decorate(row, page) {
    const status = row.status ?? 0
    const paidKnown = typeof row.paidCount === 'number'
    const needed = paidKnown ? Math.max(0, row.minMembers - row.paidCount) : null
    const full = row.joinedCount >= row.minMembers
    return { ...row, groupBuyId: row.groupBuyId || row.id, label: groupLabels[status], tone: groupTones[status],
      progressTitle: row.minMembers + ' 人团' + (status === 1 ? ' · 已满员' : full ? ' · 名额已占满' :
        needed != null && needed > 0 ? ' · 还差 ' + needed + ' 人成团' : ''),
      progress: (paidKnown ? '已支付 ' + row.paidCount : '已加入 ' + row.joinedCount) + ' / ' + row.minMembers + ' 人',
      slot: slotLabel(row), price: money(row.groupPrice), origin: money(row.originPrice ?? page.data.schedule?.price),
      url: pageUrl('member/group', { id: row.groupBuyId || row.id }), available: false, remaining: '' }
  },
  methods: {
    async onShow() {
      wx.setNavigationBarTitle?.({ title: this.scheduleId ? '拼团发现' : '我的拼团' })
      const authorized = Boolean(requireRole(0))
      this.setData({ authorized })
      if (!authorized) return
      if (this.scheduleId) this.timer = setInterval(() => this.tick(), 1000)
      return this.refresh()
    },
    onHide() { clearInterval(this.timer) },
    onUnload() { this.onHide() },
    async refresh() {
      if (!this.scheduleId) return this.fetchPage(1)
      if (this.refreshing) return
      this.refreshing = true
      this.setData({ summaryError: '' })
      try {
        await Promise.all([
          this.fetchPage(1),
          syncClock().then(() => { this.clockReady = true }, () => { this.clockReady = false }),
          this.loadSummary(),
        ])
        this.tick()
      } finally {
        this.refreshing = false
      }
    },
    async loadSummary() {
      try {
        const schedule = await request({ path: '/schedule/' + encodeURIComponent(this.scheduleId) })
        this.setData({ schedule, slot: slotLabel(schedule) })
        this.setData({ photo: await groupPhoto(schedule) })
      } catch (error) {
        this.setData({ summaryError: error.message })
      }
    },
    async loadMore() {
      await this.fetchPage(this.pageNumber + 1)
      if (this.scheduleId) this.tick()
    },
    tick() {
      const now = serverNow()
      const updates = {}
      this.data.records.forEach((row, index) => {
        const deadline = validDeadline(row.expireTime)
        const remaining = this.clockReady && deadline && (row.status ?? 0) === 0 ? countdown(deadline, now) : ''
        const available = Boolean(remaining && !row.joined && row.joinedCount < row.minMembers)
        const origin = money(row.originPrice ?? this.data.schedule?.price)
        if (remaining !== row.remaining) updates['records[' + index + '].remaining'] = remaining
        if (available !== row.available) updates['records[' + index + '].available'] = available
        if (origin !== row.origin) updates['records[' + index + '].origin'] = origin
      })
      const price = this.data.records.find((row) => (row.status ?? 0) === 0)?.price
      const heroPrice = price ? '拼团 ' + price : ''
      if (heroPrice !== this.data.heroPrice) updates.heroPrice = heroPrice
      if (Object.keys(updates).length) this.setData(updates)
    },
    clearPhoto() { this.setData({ photo: '' }) },
    backToSchedule() {
      const previous = getCurrentPages().slice(-2, -1)[0]
      if (previous?.route === 'pages/member/session/index' && previous.scheduleId === this.scheduleId) wx.navigateBack()
      else wx.redirectTo({ url: pageUrl('member/session', { id: this.scheduleId }) })
    },
    pick(event) {
      this.setData({ filter: Number(event.detail.value), records: [], more: false })
      return this.refresh()
    },
    chooseSize() {
      if (this.data.submitting) return
      if (this.data.retry) return this.create()
      wx.showActionSheet({
        itemList: sizes.map((size) => size + ' 人成团'),
        success: ({ tapIndex }) => this.create(sizes[tapIndex]),
      })
    },
    async create(minMembers) {
      if (!this.scheduleId || this.data.submitting || this.data.loading) return
      if (!this.operation) this.operation = createRequest({ path: '/group-buy', method: 'POST',
        data: { scheduleId: this.scheduleId, minMembers } })
      this.setData({ submitting: true, actionError: '' })
      try {
        const result = await this.operation()
        this.operation = null
        this.setData({ retry: false })
        wx.navigateTo({ url: pageUrl('member/group', { id: result.groupBuyId }) })
      } catch (error) {
        const retry = !error.code || error.code === 1208
        if (!retry) this.operation = null
        this.setData({ actionError: error.message, retry })
      } finally { this.setData({ submitting: false }) }
    },
  },
})
