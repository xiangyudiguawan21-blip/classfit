const env = require('../../../config/env')
const { getSession } = require('../../../services/session')
const { requireRole } = require('../../../services/navigation')
const { createRequest } = require('../../../services/request')
const { pageUrl } = require('../../../services/transaction-page')
const { goals, types } = require('../../../services/training')
const { serverNow } = require('../../../services/clock')
const { timestamp } = require('../../../services/transaction-time')

const days = Array.from({ length: 7 }, (_, index) => `第 ${index + 1} 天`)
const intensities = ['低', '中', '高']
const periods = Array.from({ length: 12 }, (_, index) => index + 1)
const choices = [days, types, intensities]

Page({
  data: { name: '', goals, goalIndex: 0, weeksIndex: 0, periods, choices, items: [], trainingDays: [], busy: false, error: '', authorized: false, draft: null },
  onLoad(options = {}) {
    this.fromAssistant = options.preview === 'assistant'
    this.opener = this.getOpenerEventChannel?.()
    this.opener?.on('planDraft', (draft) => this.showDraft(draft))
    if (this.fromAssistant) this.setData({ awaitingDraft: !this.data.draft })
    if (options.preview === 'mock' && env.USE_MOCK && env.MOCK_TRAINING_SCENARIO === 'draft') {
      const session = getSession()
      if (session?.role === 0) this.showDraft(require('../../../mock/training-drafts').createFixture(session.userId, serverNow()))
    }
  },
  showDraft(draft) {
    if (!draft?.draftId || !Array.isArray(draft.items)) return
    this.setData({ draft, awaitingDraft: false })
    wx.setNavigationBarTitle({ title: '训练计划草稿' })
  },
  onShow() { this.setData({ authorized: Boolean(requireRole(0)) }) },
  setName(event) { this.setData({ name: event.detail.value }) },
  chooseGoal(event) { this.setData({ goalIndex: Number(event.currentTarget.dataset.index) }) },
  chooseValue(event) { this.setData({ weeksIndex: Number(event.detail.value) }) },
  add(event) {
    const [day, type, intensity] = event.detail.value.map(Number)
    if (this.data.items.length >= 28) return
    const item = { key: (this.nextKey = (this.nextKey || 0) + 1), dayIndex: day + 1, courseType: types[type],
      intensity: intensity + 1, day: days[day], intensityLabel: intensities[intensity] }
    this.setItems(this.data.items.concat(item))
  },
  remove(event) {
    this.setItems(this.data.items.filter((item) => item.key !== event.currentTarget.dataset.key))
  },
  setItems(items) {
    const trainingDays = days.map((day, index) => ({
      day, items: items.filter((item) => item.dayIndex === index + 1),
    })).filter((group) => group.items.length)
    this.setData({ items, trainingDays, error: '' })
  },
  async submit() {
    if (this.data.busy || this.data.awaitingDraft) return
    const { draft, items, goalIndex, weeksIndex } = this.data
    const name = this.data.name.trim()
    if (draft && !(serverNow() < timestamp(draft.expireAt))) {
      this.setData({ error: '草稿已过期，请重新生成。' }); return
    }
    if (!draft && (!name || !items.length)) {
      this.setData({ error: '请填写计划名称并添加至少一项课程。' }); return
    }
    const data = draft ? { draftId: draft.draftId } : {
      name, goal: goals[goalIndex], weeks: periods[weeksIndex],
      items: items.map(({ dayIndex, courseType, intensity }) => ({ dayIndex, courseType, intensity })),
    }
    const key = JSON.stringify(data)
    if (this.lastKey !== key) {
      this.lastKey = key
      this.create = createRequest({ path: '/plan', method: 'POST', data })
    }
    this.setData({ busy: true, error: '' })
    try {
      const result = await this.create()
      if (this.fromAssistant) {
        this.opener?.emit('draftConfirmed')
        wx.switchTab({
          url: '/pages/member/training/index',
          fail: () => wx.redirectTo({ url: pageUrl('member/plan', { id: result.planId }) }),
        })
      } else {
        wx.redirectTo({ url: pageUrl('member/plan', { id: result.planId }) })
      }
    } catch (error) {
      this.setData({ error: error.message })
    } finally {
      this.setData({ busy: false })
    }
  },
  leave() {
    if (this.data.busy) return
    wx.navigateBack({ fail: () => wx.switchTab({ url: '/pages/member/training/index' }) })
  },
})
