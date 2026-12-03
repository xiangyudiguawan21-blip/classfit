const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { bookingStatuses, cacheDeadline, openPayment } = require('../../../services/booking-state')
const { serverNow } = require('../../../services/clock')
const { timestamp } = require('../../../services/transaction-time')
const { load } = require('../../../services/transaction-page')
const { drawCode } = require('../../../services/checkin-qr')

const liability = ['用户常规取消', '教练取消免责', '课程下架免责', '不可抗力免责']
const checkinTypes = { 1: '常规核销', 2: '异常补核销' }
const refundStatuses = ['处理中', '退款成功', '退款失败']

function ask(title, content) {
  return new Promise((resolve) => wx.showModal({
    title, content, confirmText: '确认取消',
    success: (res) => resolve(res.confirm), fail: () => resolve(false),
  }))
}

Page({
  data: { detail: null, loading: false, error: '', qr: null, qrVisible: false, qrError: '', cancelling: false, cancelResult: null },
  onLoad({ id }) { this.path = '/booking/' + encodeURIComponent(id) },
  onShow() {
    if (requireRole(0)) return this.refresh()
  },
  onHide() {
    this.stopQr()
  },
  onUnload() { this.onHide() },
  showDetail(detail) {
    const regularEnd = timestamp(detail.schedule.startTime) + 30 * 60000
    const now = serverNow()
    const pendingMakeup = detail.status === 1 && now > regularEnd && now <= regularEnd + 24 * 3600000
    const rules = (detail.cancelRuleSnapshot || []).map((rule) => ({
      ...rule, percent: Math.round(rule.feeRatio * 10000) / 100,
    }))
    this.setData({
      detail, rules, pendingMakeup, label: bookingStatuses[detail.status],
      liability: liability[detail.liabilityType], checkinLabel: checkinTypes[detail.checkinType],
      refundLabel: detail.refund ? refundStatuses[detail.refund.refundStatus ?? detail.refund.status] : '',
    })
  },
  refresh() {
    return load(this, async () => {
      const detail = await request({ path: this.path })
      this.showDetail(detail)
      if (detail.status !== 1) this.stopQr()
    })
  },
  resumePayment() {
    const { detail } = this.data
    if (detail.status !== 0 || !detail.payment) return
    cacheDeadline(detail.payment.orderNo, detail.expireTime || detail.payment.expireTime)
    openPayment(detail.payment.orderNo)
  },
  showQr() {
    if (this.data.qrVisible || !this.data.detail || this.data.detail.status !== 1) return
    this.qrGeneration = (this.qrGeneration || 0) + 1
    this.setData({ qrVisible: true, qrError: '' })
    this.qrTimer = setInterval(() => this.fetchQr(), 60000)
    this.qrClock = setInterval(() => {
      if (this.data.qr && serverNow() > timestamp(this.data.qr.expireTime)) {
        this.setData({ qr: null, qrError: '核销二维码已到期' })
        this.fetchQr()
      }
    }, 1000)
    return this.fetchQr()
  },
  stopQr() {
    this.qrGeneration = (this.qrGeneration || 0) + 1
    clearInterval(this.qrTimer)
    clearInterval(this.qrClock)
    this.setData({ qrVisible: false, qr: null, qrError: '' })
  },
  async fetchQr() {
    if (this.qrLoading || !this.data.qrVisible) return
    this.qrLoading = true
    const generation = this.qrGeneration
    try {
      const qr = await request({ path: this.path + '/qrcode' })
      if (generation !== this.qrGeneration) return
      if (serverNow() > timestamp(qr.expireTime)) throw new Error('核销二维码已到期')
      this.setData({ qr, qrError: '' }, () => {
        if (generation !== this.qrGeneration) return
        try {
          drawCode(wx.createCanvasContext('checkin'), qr.qrContent, 224)
        } catch (error) {
          this.setData({ qrError: error.message })
        }
      })
    } catch (error) {
      if (generation === this.qrGeneration) this.setData({ qr: null, qrError: error.message })
    } finally {
      this.qrLoading = false
      if (generation !== this.qrGeneration && this.data.qrVisible) this.fetchQr()
    }
  },
  async cancel() {
    if (this.data.cancelling || this.data.loading || !this.data.detail || !this.data.detail.canCancel) return
    this.setData({ cancelling: true, error: '' })
    const send = (confirmPenalty) => request({
      path: this.path + '/cancel', method: 'POST', data: { confirmPenalty },
    })
    try {
      if (!await ask('取消预约', '取消后会释放名额。扣费和退款按此预约的取消规则结算。')) return
      let result
      try {
        result = await send(false)
      } catch (error) {
        // 固定传参下，1003 是契约定义的二次扣费确认。
        if (error.code !== 1003) throw error
        if (!await ask('确认扣费', error.message)) return
        result = await send(true)
      }
      this.stopQr()
      this.setData({ cancelResult: result, cancelLabel: bookingStatuses[result.status] })
      this.showDetail({ ...this.data.detail, ...result, canCancel: false })
      await this.refresh()
    } catch (error) {
      if (error.code === 1405 || !error.code) await this.refresh()
      this.setData({ error: error.message })
    } finally {
      this.setData({ cancelling: false })
    }
  },
})
