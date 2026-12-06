const { requireRole } = require('../../../services/navigation')
const { request, createRequest } = require('../../../services/request')
const { load } = require('../../../services/transaction-page')

const pageSize = 10
const recordTypes = ['', '完课奖励', '每日签到奖励', '积分兑换', '过期扣减', '积分调整', '退款回退']

Page({
  data: { authorized: false, balance: null, goods: [], records: [], goodsPage: 0, recordsPage: 0, loading: false, dialog: null },
  onShow() {
    const authorized = Boolean(requireRole(0))
    this.setData({ authorized })
    if (authorized) return this.refresh()
  },
  refresh() {
    return load(this, async () => {
      const [balance, goods, records] = await Promise.all([
        request({ path: '/points/balance' }), this.read('goods', 1), this.read('records', 1),
      ])
      this.setData({ balance, ...goods, ...records })
    })
  },
  async read(kind, page) {
    const result = await request({ path: '/points/' + kind, query: { page, pageSize } })
    const rows = kind === 'records' ? result.records.map((row) => ({
      ...row, title: row.remark || recordTypes[row.type] || '积分变动', time: row.createTime?.slice(5, 16) || '',
    })) : result.records
    return { [kind]: page === 1 ? rows : this.data[kind].concat(rows), [kind + 'Page']: page, [kind + 'More']: page < result.pages }
  },
  more(event) {
    const { kind } = event.currentTarget.dataset
    if (!this.data[kind + 'More']) return
    return load(this, async () => this.setData(await this.read(kind, this.data[kind + 'Page'] + 1)))
  },
  async signIn() {
    if (this.data.busy || !this.data.balance || this.data.balance.todaySigned) return
    this.setData({ busy: true, actionError: '' })
    try {
      const result = await request({ path: '/points/sign-in', method: 'POST' })
      this.setData({ balance: { ...this.data.balance, points: result.points, todaySigned: result.signed, continuousDays: result.continuousDays } })
      await this.refresh()
    } catch (error) {
      if (error.code === 1203) {
        this.setData({ balance: { ...this.data.balance, todaySigned: true } })
        await this.refresh()
      } else this.setData({ actionError: error.message })
    } finally {
      this.setData({ busy: false })
    }
  },
  askExchange(event) {
    if (this.data.busy || this.data.loading) return
    const good = this.data.goods.find((row) => row.id === event.currentTarget.dataset.id)
    if (!good?.canExchange) return
    this.exchange = { good, execute: createRequest({ path: '/points/exchange', method: 'POST', data: { goodsId: good.id } }) }
    this.setData({ actionError: '', retryExchange: false, dialog: { title: '确认积分兑换', message: '本次将扣除 ' + good.costPoints + ' 积分。', confirm: '确认兑换' } })
  },
  closeDialog() { this.exchange = null; this.setData({ dialog: null }) },
  async confirmExchange() {
    if (!this.exchange || this.data.busy) return
    this.setData({ dialog: null, busy: true })
    try {
      const result = await this.exchange.execute()
      this.exchange = null
      this.setData({ actionError: '', retryExchange: false, exchangeNotice: result.status === 1 ? '兑换成功，可在「我的优惠券」查看。' : '兑换处理中，请稍后查看。' })
      await this.refresh()
    } catch (error) {
      if (!error.timeout) this.exchange = null
      this.setData({ actionError: error.message, retryExchange: Boolean(error.timeout) })
      if (!error.timeout) await this.refresh()
    } finally {
      this.setData({ busy: false })
    }
  },
})
