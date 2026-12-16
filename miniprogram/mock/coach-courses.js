const { coach, courses, paginate } = require('./catalog')
const { shanghaiTime } = require('../services/transaction-time')

const drafts = new Map()
const demoCoach = '1847362910283746302'
let serial = 0

function fields(data, previous = {}) {
  const { name, type, difficulty = 1, durationMinutes, calories = 0, coverUrl = '', description = '' } =
    { ...previous, ...data }
  return { name, type, difficulty, durationMinutes, calories, coverUrl, description }
}

function valid({ name, type, difficulty, durationMinutes, calories, coverUrl, description }) {
  const between = (number, low, high) => Number.isInteger(number) && number >= low && number <= high
  return typeof name === 'string' && name.trim().length > 0 && name.length <= 100 &&
    between(type, 1, 7) && between(difficulty, 1, 3) && between(durationMinutes, 15, 180) &&
    between(calories, 0, 2000) && typeof coverUrl === 'string' && coverUrl.length <= 255 &&
    typeof description === 'string' && description.length <= 2000
}

function coachCourses({ path, method, query, data, owner, response, ok, now }) {
  const match = /^\/coach\/course(?:\/(page|\d+)(?:\/(submit|withdraw))?)?$/.exec(path)
  if (!match) return
  if (owner.role !== 1) return response(1002, '仅教练可访问')
  const [ , id, action ] = match
  const time = shanghaiTime(now)
  const existing = courses.map((course) => ({ ...course, userId: demoCoach, auditStatus: 2, version: 3 }))
  if (id === 'page' && method === 'GET') {
    const rows = [...drafts.values()].reverse().concat(existing)
    return ok(paginate(rows.filter((row) => row.userId === owner.userId &&
      (query.auditStatus === undefined || String(row.auditStatus) === query.auditStatus) &&
      (query.status === undefined || String(row.status) === query.status) &&
      row.name.includes(query.keyword || '')), query))
  }
  if (!id && method === 'POST') {
    const draft = fields(data)
    if (!valid(draft)) return response(1003, '课程资料有误')
    const item = { ...draft, id: '1847362910285' + String(++serial).padStart(6, '0'),
      userId: owner.userId, coachId: coach.id, auditStatus: 0, status: 0, version: 0, createTime: time }
    drafts.set(item.id, item)
    return ok(item)
  }
  const item = drafts.get(id || data.id) || existing.find((row) => row.id === (id || data.id))
  if (!item) return response(1003, '课程不存在')
  if (item.userId !== owner.userId) return response(1603, '无权操作该课程')
  if (id && !action && method === 'GET') return ok(item)
  if (action === 'withdraw' && method === 'POST') {
    if (item.auditStatus !== 1) return response(1601, '当前课程状态不允许撤回')
    if (!data || data.version === undefined || data.version === null) return response(1003, '课程版本号不能为空')
    if (data.version !== item.version) return response(1208, '课程版本已更新')
    item.auditStatus = 0
  } else if ((action === 'submit' && method === 'POST') || (!id && method === 'PUT')) {
    if (![0, 3].includes(item.auditStatus)) return response(1601, '当前课程状态不允许操作')
    if (data.version !== item.version) return response(1208, '课程版本已更新')
    const updated = fields(action ? {} : data, item)
    if (!valid(updated)) return response(1003, '课程资料有误')
    Object.assign(item, updated)
    if (action) Object.assign(item, { auditStatus: 1, submitTime: time })
  } else {
    return
  }
  item.version += 1
  item.updateTime = time
  return ok(item)
}

// 测试替身模拟管理端两次独立操作，会员目录始终复用同一可见性条件。
function auditCourse(id, approved, remark = '') {
  const item = drafts.get(id)
  if (!item || item.auditStatus !== 1) throw new Error('仅待审核课程可审核')
  Object.assign(item, { auditStatus: approved ? 2 : 3, auditRemark: remark,
    auditTime: shanghaiTime(Date.now()), version: item.version + 1 })
}

function publishCourse(id) {
  const item = drafts.get(id)
  if (!item || item.auditStatus !== 2) throw new Error('仅通过审核的课程可上架')
  Object.assign(item, { status: 1, publishTime: shanghaiTime(Date.now()), version: item.version + 1 })
}

function publishedCourses() {
  return [...drafts.values()].filter((course) => course.auditStatus === 2 && course.status === 1)
    .map(({ userId, ...course }) => ({ ...course, coachName: coach.realName, avgRating: 0, reviewCount: 0 }))
}

module.exports = { coachCourses, auditCourse, publishCourse, publishedCourses }
