const { requireRole } = require('../../../services/navigation')
const { request, createRequest } = require('../../../services/request')
const { serverNow, syncClock } = require('../../../services/clock')
const { timestamp, countdown, validDeadline } = require('../../../services/transaction-time')
const { load, pageUrl, openPage } = require('../../../services/transaction-page')

const { groupLabels, groupTones, money, slotLabel, groupPhoto } = require('../../../services/group-display')

function memberStatus(member) {
  if (member.status === 3) return '已退款'
  if (member.status === 2) return '已关单'
  return member.paid ? '已支付' : '待支付占位'
}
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
      const needed = Math.max(0, group.minMembers - group.paidCount)
      const mineLabel = !mine ? '' : mine.status === 1 ? '已成团' : mine.status === 3 ? '已退款' :
        mine.status === 2 ? '已退出' : mine.paid ? '已支付，等待成团' : '已占位，待支付'
      const mineNote = !mine ? '' : mine.status === 3 ? '活动未成团，已退回原支付方式或使用的权益。' :
        mine.status === 0 && !mine.paid ? '请在个人支付截止前完成付款，付款确认后计入成团人数。' : ''
      this.setData({ group, mine: mine || null, ready, label: groupLabels[group.status], tone: groupTones[group.status],
        slot: slotLabel(group), amount: money(group.groupPrice), mineLabel, mineNote,
        mineTone: mine?.status === 0 && !mine.paid ? 'group-status-warn' : mine?.paid ? 'group-status-good' : '',
        orderLabel: mine ? memberStatus(mine) : '',
        progress: '已支付 ' + group.paidCount + ' / ' + group.minMembers + ' 人' +
          (group.status === 0 && needed ? '（还差 ' + needed + ' 人）' : ''),
        members: group.members.map((member) => ({ memberId: member.memberId,
          self: member.userId === session.userId,
          name: (member.isCreator ? '团长 ' : '') + (member.nickname || '会员'),
          label: memberStatus(member),
        })),
      })
      if (this.photoCourse !== group.scheduleId) {
        this.photoCourse = group.scheduleId
        this.loadPhoto(group)
      }
      this.tick()
    })
  },
  async loadPhoto(group) {
    let schedule = group
    if (group.courseName !== '燃脂搏击' && group.scheduleId) {
      try { schedule = await request({ path: '/schedule/' + encodeURIComponent(group.scheduleId) }) }
      catch (_) { return }
    }
    this.setData({ photo: await groupPhoto(schedule) })
  },
  clearPhoto() { this.setData({ photo: '' }) },
  tick() {
    const { group, mine, ready } = this.data
    if (!group) return
    const now = serverNow()
    const groupEnd = validDeadline(group.expireTime)
    const memberEnd = validDeadline(mine?.payExpireTime)
    const active = ready && group.status === 0 && groupEnd && now < timestamp(groupEnd)
    this.setData({
      activityEnded: Boolean(ready && groupEnd && now >= timestamp(groupEnd)),
      personalEnded: Boolean(ready && memberEnd && now >= timestamp(memberEnd)),
      activity: ready && groupEnd && group.status === 0 ? countdown(groupEnd, now) : '',
      personal: ready && memberEnd && mine && mine.status === 0 && !mine.paid ? countdown(memberEnd, now) : '',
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
