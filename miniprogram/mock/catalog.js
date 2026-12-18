const env = require('../config/env')
const { shanghaiTime, timestamp } = require('../services/transaction-time')

const venue = {
  id: '1847362910283746501', name: 'ClassFit 滨江旗舰店', city: '杭州', district: '滨江区',
  address: '江南大道 588 号 3 层', businessHours: '09:00–22:00', phone: '0571-88886666',
  status: 1, courseCount: 2, description: '请提前 10 分钟到店，自带运动鞋。',
}
const coach = { id: '1847362910283746401', realName: 'Leo', specialties: '搏击 / 体能', rating: 4.9 }
const courses = [
  { id: '1847362910283746601', name: '燃脂搏击', type: 2, difficulty: 2, description: '用基础拳腿组合完成间歇训练。', avgRating: 4.8, reviewCount: 126, coverUrl: '/assets/course-covers/boxing-card.png' },
  { id: '1847362910283746602', name: '力量入门', type: 4, difficulty: 1, description: '练习基本深蹲、推举与核心稳定。', avgRating: 4.9, reviewCount: 48, coverUrl: '/assets/course-covers/strength-card.png' },
].map((course) => ({ ...course, durationMinutes: 60, coachId: coach.id, coachName: coach.realName, status: 1 }))

const heroCovers = new Map([[courses[0].id, '/assets/course-covers/boxing-hero.png']])

const started = Math.floor(Date.now() / 1000) * 1000
const minute = 60000
const schedules = [
  { suffix: '6701', course: 0, starts: 18 * 60, sale: -1440, price: 49 },
  { suffix: '6702', course: 1, starts: 30 * 60, sale: -60, price: 59 },
  { suffix: '6703', course: 0, starts: 20 * 60, sale: 1, price: 49 },
  { suffix: '6704', course: 0, starts: 10, sale: -60, price: 49 },
  { suffix: '6705', course: 1, starts: -90, sale: -1440, price: 59 },
  { suffix: '6706', course: 0, starts: 27 * 60, sale: -60, price: 49 },
].map(({ suffix, course, starts, sale, price }) => ({
  id: '184736291028374' + suffix, venueId: venue.id, venueName: venue.name, venueAddress: venue.address,
  courseId: courses[course].id, courseName: courses[course].name, courseType: courses[course].type,
  difficulty: courses[course].difficulty, durationMinutes: 60, coachId: coach.id, coachName: coach.realName,
  startTime: shanghaiTime(started + starts * minute), endTime: shanghaiTime(started + (starts + 60) * minute),
  saleTime: shanghaiTime(started + sale * minute), capacity: suffix === '6706' ? 1 : 20, bookedCount: suffix === '6706' ? 1 : 0, waitlistCount: 0, price,
}))

const catalogVisual = ['catalog-visual', 'member-repair'].includes(env.MOCK_TRANSACTION_SCENARIO)
const galleryVenue = { ...venue, coverUrl: '/pages/member/session/group-thumbnail.png' }
const remoteVenue = { id: '1847362910283746502', name: 'ClassFit 城西运动恢复与体能训练综合体验中心',
  city: '', district: '', address: '', status: 1, courseCount: 0 }
const unavailableVenue = { id: '1847362910283746503', name: 'ClassFit 城北训练馆',
  city: '杭州', district: '拱墅区', address: '祥园路 88 号 2 层', status: 1, courseCount: 0 }
const longCourse = { id: '1847362910283746603', name: '进阶瑜伽核心稳定与全身柔韧恢复综合训练课',
  type: 1, difficulty: 2, durationMinutes: 75, coachId: coach.id, coachName: coach.realName, status: 1,
  coverUrl: null, avgRating: 0, reviewCount: 0,
  description: '从呼吸与关节热身开始，依次练习髋部活动度、核心稳定和肩背控制。训练中会提供不同难度的动作供选择。课程后半段安排全身拉伸和放松，并留出时间说明回家后如何进行恢复练习。' }

if (catalogVisual) {
  const slots = [
    ['6710', 0, 240, -45, 20, 0],
    ['6711', 1, 330, -45, 1, 1],
    ['6712', 0, 450, 240, 20, 0],
    ['6713', 0, -150, -500, 20, 5],
  ]
  for (const [suffix, course, starts, sale, capacity, bookedCount] of slots) {
    schedules.push({ ...schedules[course], id: '184736291028374' + suffix, capacity, bookedCount,
      startTime: shanghaiTime(started + starts * minute), endTime: shanghaiTime(started + (starts + 60) * minute),
      saleTime: shanghaiTime(started + sale * minute) })
  }
}

if (env.MOCK_TRANSACTION_SCENARIO === 'member-repair') {
  schedules.push({ ...schedules[0], id: '1847362910283746714',
    courseId: longCourse.id, courseName: longCourse.name, courseType: longCourse.type,
    durationMinutes: longCourse.durationMinutes, saleTime: shanghaiTime(started + 120 * minute),
    startTime: shanghaiTime(started + 2520 * minute), endTime: shanghaiTime(started + 2595 * minute),
    price: 39, bookedCount: 0 })
}

function scheduleView(row, now = Date.now()) {
  const remain = row.capacity - row.bookedCount - (row.groupLocked || 0)
  const status = now < timestamp(row.saleTime) ? 0 : now >= timestamp(row.endTime) ? 3 : remain === 0 ? 2 : 1
  return { ...row, remain, status }
}

function paginate(rows, query) {
  const page = Math.max(1, Number(query.page) || 1)
  const pageSize = Math.min(100, Math.max(1, Number(query.pageSize) || 10))
  return { total: rows.length, pages: Math.ceil(rows.length / pageSize), records: rows.slice((page - 1) * pageSize, page * pageSize) }
}

function catalogResponse({ url, method, response }) {
  if (method !== 'GET') return
  const [path, search = ''] = url.split('?')
  const query = Object.fromEntries(search.split('&').filter(Boolean).map((pair) => pair.split('=').map(decodeURIComponent)))
  const result = (data) => response(0, 'ok', data)
  const now = Date.now()
  const rows = schedules.map((row) => scheduleView(row, now)).sort((a, b) => a.startTime.localeCompare(b.startTime))
  const visibleCourses = (catalogVisual ? [courses[0], { ...courses[1], coverUrl: null }, longCourse] : courses)
    .concat(require('./coach-courses').publishedCourses())
  const venueDetailVisual = env.MOCK_TRANSACTION_SCENARIO === 'venue-detail'
  const venues = venueDetailVisual ? [galleryVenue, remoteVenue, unavailableVenue] :
    catalogVisual ? [galleryVenue, remoteVenue] : [venue]
  const [ , resource, id, suffix ] = path.split('/')
  if (resource === 'venue' && id === 'list') {
    const keyword = query.keyword || ''
    return result(paginate(venues.filter((item) => (!query.city || item.city === query.city) &&
      (item.name + item.address).includes(keyword)), query))
  }
  if (resource === 'venue' && /^\d+$/.test(id)) {
    const item = id === venue.id ? galleryVenue : venues.find((row) => row.id === id)
    if (!item) return response(1003, '场馆不存在')
    return result({ ...item, courses: id === venue.id ? visibleCourses : [], coaches: id === venue.id ? [coach] : [] })
  }
  if (resource === 'course' && id === 'list') {
    return result(paginate(visibleCourses.filter((item) => item.name.includes(query.keyword || '') &&
      (!query.type || String(item.type) === query.type) &&
      (!query.difficulty || String(item.difficulty) === query.difficulty) &&
      (!query.minRating || item.avgRating >= Number(query.minRating))), query))
  }
  if (resource === 'course' && /^\d+$/.test(id)) {
    const item = visibleCourses.find((course) => course.id === id)
    return item ? result({ ...item, coverUrl: heroCovers.get(item.id) || item.coverUrl, recentReviews: require('./reviews').publicReviews({ courseId: id }).slice(0, 3), nextSchedules: rows.filter((row) => row.courseId === id &&
      timestamp(row.startTime) > now && row.status < 2) }) : response(1003, '课程不存在')
  }
  if (resource !== 'schedule') return
  if (id === 'list') {
    if (!query.venueId && !query.courseId) return response(1003, '请至少指定场馆或课程')
    if (venueDetailVisual && query.venueId === unavailableVenue.id) return response(1500, '暂时无法获取课表')
    const filtered = rows.filter((row) => (!query.venueId || row.venueId === query.venueId) &&
      (!query.courseId || row.courseId === query.courseId) && (!query.coachId || row.coachId === query.coachId) &&
      (!query.date || row.startTime.startsWith(query.date)) &&
      (!query.startDate || row.startTime.slice(0, 10) >= query.startDate) &&
      (!query.endDate || row.startTime.slice(0, 10) <= query.endDate) &&
      (!query.type || String(row.courseType) === query.type) && (!query.status || String(row.status) === query.status))
    return result(paginate(filtered, query))
  }
  if (id === 'onsale') {
    const list = rows.filter((row) => row.status === 0 && (!query.venueId || row.venueId === query.venueId) &&
      (!query.type || String(row.courseType) === query.type) && (!query.date || row.saleTime.startsWith(query.date)))
      .sort((a, b) => a.saleTime.localeCompare(b.saleTime))
      .map((row) => ({ ...row, countdownSeconds: Math.ceil((timestamp(row.saleTime) - now) / 1000) }))
    return result({ list: list.slice(0, Number(query.limit) || 10), total: list.length, serverTime: shanghaiTime(now), timestamp: now })
  }
  if (!/^\d+$/.test(id)) return
  const row = rows.find((item) => item.id === id)
  if (!row) return response(1209, '场次不存在')
  if (suffix === 'availability') {
    if (row.status === 3) return response(1207, '该场次已结束')
    const reason = row.status === 0 ? 'NOT_ONSALE' : row.status === 2 ? 'SOLD_OUT' :
      timestamp(row.startTime) <= now ? 'ENDED' : null
    return result({ ...row, scheduleId: row.id, canBook: !reason, reason, serverTime: shanghaiTime(now) })
  }
  return result({ ...row, myBookingStatus: null, myWaitlistStatus: null, serverTime: shanghaiTime(now) })
}

module.exports = { catalogResponse, paginate, schedules, scheduleView, coach, courses }
