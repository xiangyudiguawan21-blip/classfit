const { request } = require('./request')
const { serverNow } = require('./clock')
const { shanghaiTime } = require('./transaction-time')

const groupLabels = ['拼团中', '已成团', '拼团失败']
const groupTones = ['warn', 'good', '']
const money = (amount) => amount == null ? '' : '¥' + Number(amount).toFixed(2)

function slotLabel({ startTime = '', venueName }) {
  const date = startTime.slice(0, 10)
  const day = date === shanghaiTime(serverNow()).slice(0, 10) ? '今天' : date
  return [[day, startTime.slice(11, 16)].filter(Boolean).join(' '), venueName].filter(Boolean).join(' · ')
}

async function groupPhoto(schedule) {
  if (schedule.courseName === '燃脂搏击') return '/assets/account/boxing-reservation-hero.png'
  if (!schedule.courseId) return ''
  try {
    const course = await request({ path: '/course/' + encodeURIComponent(schedule.courseId), auth: false })
    return course.coverUrl?.trim() || ''
  } catch (_) {
    return ''
  }
}

module.exports = { groupLabels, groupTones, money, slotLabel, groupPhoto }
