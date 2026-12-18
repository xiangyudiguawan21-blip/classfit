const { request } = require('../../../services/request')
const { requireRole } = require('../../../services/navigation')
const { load, openPage } = require('../../../services/transaction-page')

const auditLabels = ['草稿', '待审核', '已通过', '已驳回']
const draft = { name: '', type: 1, difficulty: 1, durationMinutes: '60', calories: '0', coverUrl: '', description: '' }

function formOf(row) {
  return { ...draft, name: row.name, type: row.type, difficulty: row.difficulty,
    durationMinutes: String(row.durationMinutes), calories: String(row.calories || 0),
    coverUrl: row.coverUrl || '', description: row.description || '' }
}

Page({
  data: { authorized: false, form: draft, course: null, editable: false, dirty: false, writing: false,
    loading: false, uncertain: false, error: '', notice: '', types: ['瑜伽', '搏击', '舞蹈', '力量', '单车', '普拉提', '其他'],
    levels: ['入门', '进阶', '高级'] },
  onLoad({ id }) {
    this.id = id
    wx.setNavigationBarTitle?.({ title: id ? '课程详情' : '新建课程' })
  },
  onShow() {
    const authorized = Boolean(requireRole(1))
    this.setData({ authorized })
    if (authorized) return this.refresh()
  },
  async read() {
    if (!this.id) return this.setData({ editable: true })
    const course = await request({ path: '/coach/course/' + encodeURIComponent(this.id) })
    this.setData({ course, label: auditLabels[course.auditStatus], editable: [0, 3].includes(course.auditStatus),
      form: formOf(course), dirty: false, coverUnavailable: false })
    wx.setNavigationBarTitle?.({ title: this.data.editable ? '编辑课程草稿' : '课程详情' })
  },
  refresh() { return load(this, () => this.read()) },
  input(event) {
    this.setData({ ['form.' + event.currentTarget.dataset.field]: event.detail.value, dirty: true })
  },
  pick(event) {
    this.setData({ ['form.' + event.currentTarget.dataset.field]: Number(event.detail.value) + 1, dirty: true })
  },
  openPage,
  hideCover() { this.setData({ coverUnavailable: true }) },
  backToCourses() {
    if (getCurrentPages().slice(-2, -1)[0]?.route === 'pages/coach/courses/index') wx.navigateBack()
    else wx.redirectTo({ url: '/pages/coach/courses/index' })
  },
  save() { return this.write('save') },
  submit() { return this.write('submit') },
  withdraw() { return this.write('withdraw') },
  async write(action) {
    const { authorized, course, editable, dirty, writing, loading, form } = this.data
    if (!authorized || writing || loading || this.data.uncertain) return
    if ((action === 'save' && !editable) || (action === 'submit' && (!course || !editable || dirty)) ||
      (action === 'withdraw' && (!course || course.auditStatus !== 1))) return

    const version = course && course.version
    let options = { path: '/coach/course/' + encodeURIComponent(this.id) + '/' + action, method: 'POST' }
    if (action === 'submit' || action === 'withdraw') options.data = { version }
    if (action === 'save') {
      const name = form.name.trim()
      const durationMinutes = Number(form.durationMinutes)
      const calories = Number(form.calories || 0)
      if (!name || name.length > 100 || !/^\d+$/.test(form.durationMinutes) || durationMinutes < 15 || durationMinutes > 180 ||
        !/^\d*$/.test(form.calories) || calories < 0 || calories > 2000) {
        return this.setData({ error: '请填写课程名称、15–180 分钟时长和 0–2000 千卡热量。' })
      }
      options = { path: '/coach/course', method: course ? 'PUT' : 'POST', data: { ...form, name, durationMinutes,
        calories, coverUrl: form.coverUrl.trim(), ...(course ? { id: course.id, version } : {}) } }
    }
    this.setData({ writing: true, error: '', notice: '' })
    try {
      const result = await request(options)
      this.id = result.id
      this.setData({ editable: false, dirty: false, course: { ...course, ...result },
        label: auditLabels[result.auditStatus], notice: { save: '草稿已保存', submit: '已提交审核', withdraw: '已撤回审核' }[action] })
      await this.read()
    } catch (error) {
      if (action === 'save' && !this.id && !error.code) {
        this.setData({ uncertain: true, error: '暂无法确认草稿是否保存。请先到我的课程查看。' })
        return
      }
      if ([1208, 1601].includes(error.code)) {
        this.setData({ editable: false })
        try { await this.read() } catch (_) { /* 保留冲突信息，等待手动刷新。 */ }
      }
      this.setData({ error: error.code === 1208 ? '课程版本已变化，请核对最新资料后重新操作。' : error.message })
    } finally {
      this.setData({ writing: false })
    }
  },
})
