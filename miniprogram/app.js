const { installAuthRecovery } = require('./services/auth')
const { startClockSync, stopClockSync } = require('./services/clock')

App({
  onLaunch() {
    installAuthRecovery()
  },
  onShow() {
    startClockSync()
  },
  onHide() {
    stopClockSync()
  },
})
