const { requireRole } = require('../../../services/navigation')
const { request, createRequest } = require('../../../services/request')
const { serverNow, syncClock } = require('../../../services/clock')
const { timestamp, countdown, validDeadline } = require('../../../services/transaction-time')
const { load, pageUrl, openPage } = require('../../../services/transaction-page')

const labels = ['拼团中', '已成团', '拼团失败']
Page({
  data: { group: null, mine: null, loading: false, error: '', actionError: '', working: false, retry: false },
  onLoad({ id }) { this.id = id; this.path = '/group-buy/' + encodeURIComponent(id) },
  onShow() {
    if (!requireRole(0, pageUrl('member/group', { id: this.id }))) return
    this.timer = setInterval(() => this.tick(), 1000)
    this.poll = setInterval(() => { if (!this.data.working) this.refresh() }, 10000)
    return this.refresh()
  },
  onHide() { clearInterval(this.timer); clearInterval(this.poll) },
  onUnload() { this.onHide() },
  onShareAppMessage() {
    return { title: this.data.group?.courseName ? '一起练 · ' + this.data.group.courseName : 'ClassFit 拼团',
      path: pageUrl('member/group', { id: this.id }) }
  },
  async refresh() {
    const session = requireRole(0)
    if (!session) return
    return load(this, async () => {
      const [group, ready] = await Promise.all([request({ path: this.path }), syncClock().then(() => true, () => false)])
      const mine = group.members.find((member) => member.userId === session.userId)
      this.setData({ group, mine: mine || null, ready, label: labels[group.status] })
      this.tick()
    })
  },
  tick() {
    const { group, mine, ready } = this.data
    if (!group) return
    const now = serverNow()
    const groupEnd = validDeadline(group.expireTime)
    const memberEnd = validDeadline(mine?.payExpireTime)
    const active = ready && group.status === 0 && groupEnd && now < timestamp(groupEnd)
    this.setData({
      activity: ready && group.status === 0 ? countdown(groupEnd, now) : '',
      personal: ready && mine && mine.status === 0 && !mine.paid ? countdown(memberEnd, now) : '',
      canJoin: Boolean(active && !mine && group.joinedCount < group.minMembers),
      canPay: Boolean(active && mine && mine.status === 0 && !mine.paid && mine.paymentOrderId &&
        mine.paymentOrderNo && memberEnd && now < timestamp(memberEnd)),
    })
  },
  pay() {
    this.tick()
    if (!this.data.canPay) return
    wx.navigateTo({ url: pageUrl('member/payment', { orderNo: this.data.mine.paymentOrderNo,
      paymentOrderId: this.data.mine.paymentOrderId, groupBuyId: this.id }) })
  },
  async join() {
    this.tick()
    if (!this.data.canJoin || this.data.working || this.data.loading) return
    if (!this.operation) this.operation = createRequest({ path: this.path + '/join', method: 'POST', data: {},
      canSend: () => { this.tick(); return this.data.canJoin } })
    this.setData({ working: true, actionError: '' })
    try {
      const result = await this.operation()
      this.operation = null
      this.setData({ retry: false })
      await this.refresh()
      if (result.needPay) this.pay()
    } catch (error) {
      const retry = !error.code || error.code === 1208
      if (!retry) this.operation = null
      this.setData({ actionError: error.message, retry })
      if ([1403, 1203, 1201].includes(error.code)) await this.refresh()
    } finally { this.setData({ working: false }) }
  },
  openPage,
})
