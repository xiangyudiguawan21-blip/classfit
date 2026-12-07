const env = require('../config/env')
const { paginate } = require('./catalog')
const { bookings } = require('./booking')
const { shanghaiTime } = require('../services/transaction-time')

const reviews = [{
  id: '1847362910283747301', courseId: '1847362910283746601', coachId: '1847362910283746401', courseName: '燃脂搏击',
  coachName: 'Leo', nickname: '练习会员', rating: 5, content: '教练把动作分步骤讲得很清楚。',
  tags: ['讲解清楚'], status: 1, anonymous: false, createTime: shanghaiTime(Date.now() - 86400000),
}]
let serial = 0

function visibleReviews() {
  if (env.MOCK_TRANSACTION_SCENARIO !== 'member-repair') return reviews
  return reviews.concat({ ...reviews.find((row) => row.id === '1847362910283747301'),
    id: '1847362910283747302', userId: '1847362910283746305', nickname: '演示会员',
    rating: 4, content: '节奏清晰，练完有充足时间放松。', tags: ['节奏清晰', '强度适中'],
    images: ['/assets/account/boxing-reservation.png'], createTime: shanghaiTime(Date.now() - 3600000) })
}

function hasReview(bookingId) { return reviews.some((row) => row.bookingId === bookingId) }

function publicReviews(query, owner) {
  const matches = visibleReviews().filter((row) => row.status === 1 && (!query.courseId || row.courseId === query.courseId) &&
    (!query.coachId || row.coachId === query.coachId) && (!query.rating || String(row.rating) === query.rating) &&
    (query.hasImage !== 'true' || row.images?.length)).sort((a, b) =>
    (query.sortBy === 'rating' ? b.rating - a.rating : 0) || b.createTime.localeCompare(a.createTime) || b.id.localeCompare(a.id))
  return matches.map(({ userId, bookingId, ...row }) => ({ ...row, nickname: row.anonymous ? '练**' : row.nickname,
    isMine: Boolean(owner && owner.userId === userId) }))
}

function reviewsResponse({ path, method, query, data, owner, response, ok, now }) {
  if (path === '/review/list' && method === 'GET') {
    if (!query.courseId && !query.coachId) return response(1003, '请指定课程或教练')
    return ok(paginate(publicReviews(query, owner), query))
  }
  if (path === '/review/my' && method === 'GET') {
    if (owner.role !== 0) return response(1002, '仅会员可访问')
    return ok(paginate(visibleReviews().filter((row) => row.userId === owner.userId &&
      (query.status === undefined || String(row.status) === query.status)).map(({ userId, ...row }) => row), query))
  }
  if (path !== '/review' || method !== 'POST') return
  if (owner.role !== 0) return response(1002, '仅会员可评价')
  const { bookingId, rating, content = '', tags = [], anonymous = false } = data
  const booking = bookings.find((row) => row.id === bookingId)
  if (booking && booking.userId !== owner.userId) return response(1002, '无权评价该预约')
  if (!booking || booking.status !== 3) return response(1003, '仅已完成的预约可评价')
  if (hasReview(bookingId)) return response(1203, '该预约已评价')
  if (!Number.isInteger(rating) || rating < 1 || rating > 5 || typeof content !== 'string' || content.length > 500 ||
    !Array.isArray(tags) || tags.length > 5 || tags.some((tag) => typeof tag !== 'string' || tag.length > 10) ||
    typeof anonymous !== 'boolean') return response(1003, '评价内容有误')
  const { courseId, courseName, coachId, coachName } = booking.schedule
  const row = { id: '1847362910289' + String(++serial).padStart(6, '0'), bookingId, rating, content, tags,
    anonymous, status: 0, nickname: owner.nickname, userId: owner.userId, courseId, courseName, coachId,
    coachName, createTime: shanghaiTime(now) }
  reviews.unshift(row)
  return ok({ reviewId: row.id, bookingId, rating, status: row.status, pointsEarned: 0, createTime: row.createTime })
}

module.exports = { reviewsResponse, publicReviews, hasReview }
