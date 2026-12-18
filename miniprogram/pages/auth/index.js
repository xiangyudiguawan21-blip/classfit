const env = require('../../config/env')
const auth = require('../../services/auth')
const { getSession } = require('../../services/session')
const { openRoleHome } = require('../../services/navigation')

Page({
  data: { phoneMode: false, registering: false, pending: '', error: '', mock: env.USE_MOCK },

  onShow() {
    const session = getSession()
    if (session) openRoleHome(session)
  },

  choosePhone() {
    if (!this.data.pending) this.setData({ phoneMode: true, error: '' })
  },

  chooseMethod() {
    if (!this.data.pending) this.setData({ phoneMode: false, registering: false, error: '' })
  },

  toggleMode() {
    if (this.data.pending) return
    const registering = !this.data.registering
    this.setData({ registering, error: '' })
  },

  clearError() {
    if (this.data.error) this.setData({ error: '' })
  },

  submitPassword(event) {
    if (this.data.pending) return
    const { phone, password, nickname, code } = event.detail.value
    const data = { phone: phone.trim(), password }
    if (!/^1[3-9]\d{9}$/.test(data.phone)) {
      this.setData({ error: '请输入有效的 11 位手机号' })
      return
    }
    if (this.data.registering) {
      if (!/^(?=.*[a-z])(?=.*\d).{6,32}$/i.test(password)) {
        this.setData({ error: '密码需 6~32 位且包含字母与数字' })
        return
      }
      if (nickname && nickname.trim()) data.nickname = nickname.trim()
      if (code && code.trim()) data.code = code.trim()
      return this.authenticate('password', () => auth.register(data))
    }
    if (!password) {
      this.setData({ error: '请输入密码' })
      return
    }
    return this.authenticate('password', () => auth.login(data))
  },

  submitWechat() {
    return this.authenticate('wechat', auth.loginWithWechat)
  },

  async authenticate(method, action) {
    if (this.data.pending) return
    this.setData({ pending: method, error: '' })
    try {
      openRoleHome(await action())
    } catch (error) {
      this.setData({ error: error.message || '登录暂不可用，请稍后重试' })
    } finally {
      this.setData({ pending: '' })
    }
  },
})
