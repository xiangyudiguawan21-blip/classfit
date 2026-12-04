const { getSession, clearSession } = require('./session')

const loginPath = '/pages/auth/index'
const memberPath = '/pages/member/booking/index'
const coachPath = '/pages/coach/workbench/index'

let memberReturn

function showLogin(memberDestination) {
  if (memberDestination) memberReturn = memberDestination
  const pages = getCurrentPages()
  const current = pages[pages.length - 1]
  if (!current || '/' + current.route !== loginPath) wx.reLaunch({ url: loginPath })
}

function openRoleHome(session) {
  const destination = memberReturn
  memberReturn = undefined
  if (session.role === 0 && destination) return wx.reLaunch({ url: destination })
  if (session.role === 0) wx.switchTab({ url: memberPath })
  if (session.role === 1) wx.reLaunch({ url: coachPath })
}

function requireRole(role, memberDestination) {
  const session = getSession()
  if (!session) {
    showLogin(memberDestination)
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
