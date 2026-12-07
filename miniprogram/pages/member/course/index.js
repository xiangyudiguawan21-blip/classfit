const { request } = require('../../../services/request')
const { requireRole } = require('../../../services/navigation')
const { load, openPage, courseDisplay, scheduleDisplay, hideDetailPhoto } = require('../../../services/transaction-page')

Page({
  data: { detail: null, loading: false, error: '' },
  onLoad({ id }) { this.id = id },
  onShow() { if (requireRole(0)) return this.refresh() },
  refresh() {
    return load(this, async () => {
      const detail = await request({ path: '/course/' + encodeURIComponent(this.id), auth: false })
      const display = courseDisplay(detail)
      if (display.photo === this.failedPhoto) display.photo = ''
      this.setData({ detail: { ...display, nextSchedules: (detail.nextSchedules || []).map(scheduleDisplay),
        recentReviews: detail.recentReviews || [] } })
    })
  },
  openPage,
  photoFailed: hideDetailPhoto,
})
