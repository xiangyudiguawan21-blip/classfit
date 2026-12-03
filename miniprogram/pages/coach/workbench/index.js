const { requireRole, signOutLocally } = require('../../../services/navigation')

Page({
  data: { authorized: false, nickname: '' },

  onShow() {
    const session = requireRole(1)
    this.setData({ authorized: Boolean(session), nickname: session ? session.nickname : '' })
  },

  signOut: signOutLocally,
})
