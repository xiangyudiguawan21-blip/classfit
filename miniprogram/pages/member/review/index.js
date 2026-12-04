const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { load, openPage } = require('../../../services/transaction-page')

Page({
  data: { booking: null, rating: 0, stars: [1, 2, 3, 4, 5], content: '', tags: '', anonymous: false,
    loading: false, submitting: false, error: '', notice: '' },
  onLoad({ bookingId }) { this.bookingId = bookingId },
  onShow() { if (requireRole(0)) return this.refresh() },
  refresh() {
    return load(this, async () => {
      const booking = await request({ path: '/booking/' + encodeURIComponent(this.bookingId) })
      this.setData({ booking })
    })
  },
  rate(event) { this.setData({ rating: Number(event.currentTarget.dataset.rating) }) },
  input(event) { this.setData({ [event.currentTarget.dataset.field]: event.detail.value }) },
  toggle(event) { this.setData({ anonymous: event.detail.value }) },
  async submit() {
    const { booking, rating, content, anonymous, submitting, loading } = this.data
    if (submitting || loading || !booking?.canReview) return
    const tags = [...new Set(this.data.tags.split(/[,，、]/).map((tag) => tag.trim()).filter(Boolean))]
    if (!Number.isInteger(rating) || rating < 1 || rating > 5) return this.setData({ error: '请先选择 1–5 星评分。' })
    if (content.length > 500 || tags.length > 5 || tags.some((tag) => tag.length > 10)) {
      return this.setData({ error: '正文最多 500 字，最多填写 5 个标签，每个标签最多 10 字。' })
    }
    this.setData({ submitting: true, error: '' })
    try {
      const result = await request({ path: '/review', method: 'POST', data: { bookingId: booking.id, rating,
        content: content.trim(), tags, anonymous } })
      this.setData({ booking: { ...booking, canReview: false },
        notice: ['评价已提交，等待审核。', '评价已发布。', '评价已提交，当前已隐藏。'][result.status] || '评价已提交。' })
    } catch (error) {
      if (error.code === 1203) this.setData({ booking: { ...booking, canReview: false } })
      this.setData({ error: error.message })
    } finally { this.setData({ submitting: false }) }
  },
  openPage,
})
