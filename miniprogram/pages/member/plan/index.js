const { requireRole } = require('../../../services/navigation')
const { request, createRequest } = require('../../../services/request')
const { load, openPage } = require('../../../services/transaction-page')
const { planStatuses, planItem } = require('../../../services/training')

const dialogs = {
  execute: { title: '确认执行训练计划', message: '从明天起按计划匹配课型。有余位时创建预约，付费课需完成支付。满额时尝试加入候补。', confirm: '确认执行' },
  abandon: { title: '确认放弃训练计划', message: '已有预约和候补保留。', cancel: '暂不放弃', confirm: '确认放弃', danger: true },
}

Page({
  data: { authorized: false, plan: null, items: [], dialog: null, busy: false, loading: false },
  onLoad({ id }) { this.path = '/plan/' + encodeURIComponent(id) },
  onShow() {
    const authorized = Boolean(requireRole(0))
    this.setData({ authorized })
    if (authorized) return this.refresh()
  },
  refresh() {
    return load(this, async () => {
      const plan = await request({ path: this.path })
      const result = this.data.result || plan.lastExecution || null
      const outcomes = new Map((result?.items || []).map((item) => [item.itemId, item]))
      const items = plan.items.map((item) => planItem(item, outcomes.get(item.id)))
      const pending = items.filter((item) => item.label === '待执行').length
      const booked = items.filter((item) => ['已预约', '已完成'].includes(item.label)).length
      const waiting = items.filter((item) => item.label === '候补中').length
      const partial = Boolean(result && (result.failedCount || result.skippedCount || result.waitlistCount))
      const badge = partial && plan.status === 1 ? { label: '部分完成', tone: 'warn' } : planStatuses[plan.status]
      this.setData({ plan, result, items, pending, booked, waiting, badge, partial,
        canExecute: (plan.status === 0 || plan.status === 1) && pending > 0 && !result,
        canAbandon: plan.status === 0 || plan.status === 1 })
    })
  },
  ask(event) {
    const action = event.currentTarget.dataset.action
    if (this.data.busy || this.data.loading || !(action === 'execute' ? this.data.canExecute : this.data.canAbandon)) return
    this.action = action
    this.setData({ dialog: dialogs[action], actionError: '' })
  },
  closeDialog() { this.action = ''; this.setData({ dialog: null }) },
  async confirm() {
    if (this.data.busy || !this.action || !this.data.dialog) return
    const action = this.action
    this.closeDialog()
    this.setData({ busy: true, actionError: '' })
    try {
      if (action === 'execute') {
        if (!this.executePlan) {
          this.executePlan = createRequest({ path: this.path + '/execute', method: 'POST', data: { autoWaitlist: true } })
        }
        this.setData({ result: await this.executePlan() })
        this.executePlan = null
      } else {
        await request({ path: this.path, method: 'DELETE' })
        this.setData({ result: null })
      }
    } catch (error) {
      if (action === 'execute' && !error.timeout) this.executePlan = null
      this.setData({ actionError: error.message })
    } finally {
      await this.refresh()
      this.setData({ busy: false })
    }
  },
  openItem(event) { if (event.currentTarget.dataset.url) openPage(event) },
  goTraining() { wx.switchTab({ url: '/pages/member/training/index' }) },
})
