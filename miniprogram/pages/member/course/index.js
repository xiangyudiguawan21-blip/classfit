const { request } = require('../../../services/request')
const { requireRole } = require('../../../services/navigation')
const { load, openPage } = require('../../../services/transaction-page')

Page({
  data: { detail: null, loading: false, error: '' },
  onLoad({ id }) { this.id = id },
  onShow() { if (requireRole(0)) return this.refresh() },
  refresh() {
    return load(this, async () => {
      const detail = await request({ path: '/course/' + encodeURIComponent(this.id) })
      this.setData({ detail })
    })
  },
  openPage,
})
