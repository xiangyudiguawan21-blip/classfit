const { getSession, clearSession } = require('./session')

const loginPath = '/pages/auth/index'
const memberPath = '/pages/member/booking/index'
const coachPath = '/pages/coach/workbench/index'

function showLogin() {
  const pages = getCurrentPages()
  const current = pages[pages.length - 1]
  if (!current || '/' + current.route !== loginPath) wx.reLaunch({ url: loginPath })
}

function openRoleHome(session) {
  if (session.role === 0) wx.switchTab({ url: memberPath })
  if (session.role === 1) wx.reLaunch({ url: coachPath })
}

function requireRole(role) {
  const session = getSession()
  if (!session) {
    showLogin()
    return null
  }
  if (session.role !== role) {
    openRoleHome(session)
    return null
  }
  return session
}

function signOutLocally() {
  clearSession()
  showLogin()
}

module.exports = { showLogin, openRoleHome, requireRole, signOutLocally }
