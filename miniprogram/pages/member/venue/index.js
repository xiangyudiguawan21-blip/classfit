const { request } = require('../../../services/request')
const { requireRole } = require('../../../services/navigation')
const { serverNow } = require('../../../services/clock')
const { shanghaiTime, timestamp } = require('../../../services/transaction-time')
const { load, openPage, venueDisplay, scheduleDisplay, hideDetailPhoto } = require('../../../services/transaction-page')

Page({
  data: { detail: null, loading: false, error: '', sessions: [], scheduleError: '' },
  onLoad({ id }) { this.id = id },
  onShow() { if (requireRole(0)) return this.refresh() },
  refresh() {
    return load(this, async () => {
      const detail = await request({ path: '/venue/' + encodeURIComponent(this.id), auth: false })
      const display = venueDisplay(detail)
      if (display.photo === this.failedPhoto) display.photo = ''
      const address = detail.address?.trim() ? display.fullAddress : ''
      const businessHours = detail.businessHours?.trim()
      const phone = detail.phone?.trim()
      const description = detail.description?.trim()
      const badge = ({ 0: '暂停营业', 1: '营业中' })[detail.status] || ''
      this.setData({ detail: { ...display, badge, address, businessHours, phone, description,
        hasInfo: Boolean(address || businessHours || phone || description),
        courses: detail.courses || [], coaches: detail.coaches || [] } })
      await this.loadSessions()
    })
  },
  async loadSessions() {
    this.setData({ scheduleError: '' })
    try {
      const now = serverNow()
      const startDate = shanghaiTime(now).slice(0, 10)
      const endDate = shanghaiTime(now + 6 * 86400000).slice(0, 10)
      const { records } = await request({ path: '/schedule/list', auth: false,
        query: { venueId: this.id, status: 1, startDate, endDate } })
      this.setData({ sessions: records.filter((row) => timestamp(row.startTime) > now).slice(0, 3).map(scheduleDisplay) })
    } catch (error) {
      this.setData({ sessions: [], scheduleError: error.message || '请稍后重试' })
    }
  },
  openPage,
  photoFailed: hideDetailPhoto,
})
