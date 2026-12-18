const { requireRole, signOutLocally } = require('../../services/navigation')

function memberTab(title, description, showAccount = false) {
  Page({
    data: { title, description, showAccount, nickname: '', authorized: false },
    onShow() {
      const session = requireRole(0)
      this.setData({ authorized: Boolean(session), nickname: session ? session.nickname : '' })
    },
    signOut: signOutLocally,
  })
}

module.exports = { memberTab }
