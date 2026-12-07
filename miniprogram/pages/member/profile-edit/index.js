const { requireRole } = require('../../../services/navigation')
const { request } = require('../../../services/request')
const { load } = require('../../../services/transaction-page')

Page({
  data: { profile: null, loading: false, saving: false, error: '', nicknameError: '', notice: '',
    genders: ['未设置', '男', '女'], nickname: '', gender: 0, phone: '' },
  onShow() { if (requireRole(0)) return this.refresh() },
  refresh() {
    return load(this, async () => {
      const profile = await request({ path: '/user/info' })
      const phone = profile.phone ? profile.phone.replace(/^(\d{3})\d{4}(\d{4})$/, '$1****$2') : '未绑定'
      this.setData({ profile, nickname: profile.nickname || '', gender: profile.gender || 0, phone })
    })
  },
  changeNickname({ detail }) { this.setData({ nickname: detail.value, notice: '', error: '', nicknameError: '' }) },
  changeGender({ detail }) { this.setData({ gender: Number(detail.value), notice: '', error: '' }) },
  clearAvatar() { this.setData({ 'profile.avatarUrl': '' }) },
  async save() {
    const { profile, saving, nickname, gender } = this.data
    if (!profile || saving) return
    const name = nickname.trim()
    if (!name) return this.setData({ nicknameError: '请输入昵称', error: '', notice: '' })
    this.setData({ saving: true, error: '', nicknameError: '', notice: '' })
    try {
      await request({ path: '/user/info', method: 'PUT', data: { nickname: name, gender } })
      this.setData({ nickname: name, notice: '资料已保存' })
    } catch (error) {
      this.setData({ error: error.message })
    } finally {
      this.setData({ saving: false })
    }
  },
})
