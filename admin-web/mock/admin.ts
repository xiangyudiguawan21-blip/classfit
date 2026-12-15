import { mockKnowledge } from './knowledge'
import { mockBookings } from './bookings'
import { mockGovernance } from './governance'
import { mockOperations } from './operations'
import { randomUUID } from 'node:crypto'
import type { IncomingMessage, ServerResponse } from 'node:http'
import type { Plugin } from 'vite'
import type { AdminInfo, ApiEnvelope, Summary, TopCourses } from '../src/api/types'
import { mockCourses } from './courses'
import { mockSchedules, mockScheduleClock } from './schedules'
import { todayInShanghai } from '../src/date'

const admin: AdminInfo = {
  id: '1847362910283746001',
  phone: '18800000001',
  nickname: 'Mock 管理员',
  avatarUrl: '',
  role: 2,
  permissions: ['dashboard', 'course', 'schedule', 'booking', 'venue', 'coach', 'cancel-rule', 'user', 'coupon', 'points', 'review', 'knowledge', 'risk'],
  lastLoginTime: '',
}

const rankings: TopCourses = {
  days: 30,
  list: [
    { rank: 1, courseId: '1847362910283746601', courseName: '燃脂搏击', type: 2, bookingCount: 28, checkedInCount: 24, revenue: 1372, avgRating: 4.8, occupancyRate: 0.82 },
    { rank: 2, courseId: '1847362910283746602', courseName: '体能基础', type: 2, bookingCount: 16, checkedInCount: 12, revenue: 640, avgRating: 4.6, occupancyRate: 0.7 },
  ],
}

function summaryFor(date: string): Summary {
  const sample = date === todayInShanghai()
  return {
    date,
    bookingCount: sample ? 12 : 0,
    checkedInCount: sample ? 8 : 0,
    noShowCount: sample ? 2 : 0,
    pendingRefundCount: sample ? 1 : 0,
    activeGroupBuyCount: sample ? 3 : 0,
    activeWaitlistCount: 0,
    pendingReviewCount: 0,
    capacityTotal: sample ? 20 : 0,
    bookedTotal: sample ? 12 : 0,
    occupancyRate: sample ? 0.6 : 0,
    checkinRate: sample ? 0.67 : 0,
    noShowRate: sample ? 0.17 : 0,
    revenue: sample ? 240 : 0,
    newUserCount: 0,
  }
}

function respond<T>(response: ServerResponse, code: number, msg: string, data: T) {
  const body: ApiEnvelope<T> = { code, msg, data }
  response.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' })
  response.end(JSON.stringify(body))
}

async function readBody(request: IncomingMessage): Promise<Record<string, unknown>> {
  let body = ''
  for await (const chunk of request) {
    body += chunk
    if (body.length > 16384) throw new Error('Invalid body')
  }
  return JSON.parse(body)
}

export function adminMock(): Plugin {
  const bookings = mockBookings()
  const governance = mockGovernance()
  const operations = mockOperations()
  const knowledge = mockKnowledge()
  const operationPages = new Map<string, (query: URLSearchParams) => ApiEnvelope<unknown>>([
    ['/knowledge/page', knowledge.page], ['/risk/list', knowledge.risk],
    ['/coupon/page', operations.couponPage], ['/points-goods/page', operations.goodsPage], ['/review/page', operations.reviewPage],
  ])
  const operationWrites = new Map<string, (input: Record<string, unknown>) => ApiEnvelope<unknown>>([
    ['POST /knowledge', knowledge.create], ['PUT /knowledge', knowledge.edit], ['PUT /knowledge/status', knowledge.status],
    ['POST /coupon', operations.couponCreate], ['PUT /coupon/status', operations.couponStatus],
    ['POST /points-goods', operations.goodsCreate], ['PUT /points-goods', operations.goodsUpdate],
    ['PUT /review/status', operations.reviewStatus],
  ])
  const course = mockCourses()
  const schedules = mockSchedules(course.find)
  const sessions = new Map<string, { signedInAt: number; expiry: number }>()
  return {
    name: 'classfit-admin-mock',
    configureServer(server) {
      server.middlewares.use('/dev-api/common/time', (_request, response) => {
        const result = mockScheduleClock()
        respond(response, result.code, result.msg, result.data)
      })
      server.middlewares.use('/dev-api/admin', async (request, response) => {
        const { pathname, searchParams } = new URL(request.url || '/', 'http://classfit.mock')
        const method = request.method

        if (pathname === '/login' && method === 'POST') {
          let phone: unknown, password: unknown
          try {
            ({ phone, password } = await readBody(request))
          } catch {
            return respond(response, 1003, '请输入正确的手机号和密码。', null)
          }
          if (phone === '18800000002' && password === 'MockFit123') {
            return respond(response, 1002, '该账号无管理端权限。', null)
          }
          if (phone !== admin.phone || password !== 'MockFit123') {
            return respond(response, 1003, '账号或密码错误。', null)
          }

          const token = 'classfit-mock-' + randomUUID()
          const signedInAt = Date.now()
          const expiry = signedInAt + 3_600_000
          sessions.set(token, { signedInAt, expiry })
          return respond(response, 0, 'ok', {
            token, adminId: admin.id, nickname: admin.nickname, role: 2, terminal: 'admin',
            expireTime: shanghaiDateTime(expiry),
          })
        }

        const token = request.headers.authorization?.replace(/^Bearer /, '') ?? ''
        const session = sessions.get(token)
        if (!session || session.expiry <= Date.now()) {
          sessions.delete(token)
          return respond(response, 1001, '登录已过期，请重新登录。', null)
        }
        if (method === 'POST' && pathname === '/knowledge/import') {
          try {
            const result = await knowledge.import(request)
            return respond<unknown>(response, result.code, result.msg, result.data)
          } catch {
            return respond(response, 1003, '无法读取导入参数。', null)
          }
        }
        const retryKnowledge = pathname.match(/^\/knowledge\/(\d+)\/retry-index$/)
        if (method === 'POST' && retryKnowledge) {
          const result = knowledge.retry(retryKnowledge[1])
          return respond(response, result.code, result.msg, result.data)
        }
        const readOperation = method === 'GET' ? operationPages.get(pathname) : undefined
        if (readOperation) {
          const result = readOperation(searchParams)
          return respond<unknown>(response, result.code, result.msg, result.data)
        }
        const writeOperation = operationWrites.get(method + ' ' + pathname)
        if (writeOperation) {
          try {
            const result = writeOperation(await readBody(request))
            return respond(response, result.code, result.msg, result.data)
          } catch {
            return respond(response, 1003, '请求参数有误。', null)
          }
        }
        if (method === 'GET' && (pathname === '/cancel-rule/list' || pathname === '/user/page')) {
          const result = pathname === '/cancel-rule/list' ? governance.rules() : governance.page(searchParams)
          return respond<unknown>(response, result.code, result.msg, result.data)
        }
        if (method === 'PUT' && (pathname === '/cancel-rule' || pathname === '/user/status')) {
          try {
            const body = await readBody(request)
            const result = pathname === '/cancel-rule' ? governance.replace(body) : governance.status(body)
            return respond<unknown>(response, result.code, result.msg, result.data)
          } catch {
            return respond(response, 1003, '请求参数有误。', null)
          }
        }
        if (pathname === '/booking/page' && method === 'GET') {
          return respond(response, 0, 'ok', bookings.page(searchParams))
        }
        const match = pathname.match(/^\/booking\/(\d+)(\/refund)?$/)
        if (match) {
          const order = bookings.find(match[1])
          if (!order) return respond(response, 1003, '预约不存在', null)
          if (method === 'GET' && !match[2]) return respond(response, 0, 'ok', order)
          if (method === 'POST' && match[2]) {
            const result = bookings.refund(order, String(request.headers['idempotency-key'] || ''), await readBody(request))
            return respond(response, result.code, result.msg, result.data)
          }
        }
        if (pathname === '/info' && method === 'GET') {
          return respond(response, 0, 'ok', { ...admin, lastLoginTime: shanghaiDateTime(session.signedInAt) })
        }
        if (pathname === '/logout' && method === 'POST') {
          sessions.delete(token)
          return respond(response, 0, 'ok', null)
        }
        if (pathname === '/dashboard/summary' && method === 'GET') {
          const date = searchParams.get('date') ?? todayInShanghai()
          return respond(response, 0, 'ok', summaryFor(date))
        }
        if (pathname === '/dashboard/top-courses' && method === 'GET') {
          return respond(response, 0, 'ok', rankings)
        }
        if (method === 'GET' && (pathname === '/course/page' || pathname === '/course/audit/page')) {
          const result = course.list(searchParams, pathname === '/course/audit/page')
          return respond(response, result.code, result.msg, result.data)
        }
        if (method === 'PUT' && (pathname === '/course/audit' || pathname === '/course/status')) {
          try {
            const data = await readBody(request)
            const result = pathname === '/course/audit' ? course.audit(data) : course.publish(data)
            return respond(response, result.code, result.msg, result.data)
          } catch {
            return respond(response, 1003, '请求参数有误。', null)
          }
        }
        if (method === 'GET' && (pathname === '/venue/page' || pathname === '/coach/page' || pathname === '/schedule/page')) {
          const list = pathname === '/venue/page' ? schedules.venues : pathname === '/coach/page' ? schedules.coaches : schedules.list
          const result = list(searchParams)
          return respond(response, result.code, result.msg, result.data)
        }
        const resourceRoute = pathname.match(/^\/(venue|coach)(\/status)?$/)
        if (resourceRoute && (method === 'PUT' || (method === 'POST' && !resourceRoute[2]))) {
          try {
            const kind = resourceRoute[1] === 'venue' ? 'venue' : 'coach'
            const data = await readBody(request)
            const result = resourceRoute[2] ? schedules.resourceStatus(kind, data) : schedules.saveResource(kind, data, method)
            return respond(response, result.code, result.msg, result.data)
          } catch {
            return respond(response, 1003, '请求参数有误。', null)
          }
        }
        if ((method === 'POST' || method === 'PUT') && (pathname === '/course' || pathname === '/schedule' || pathname === '/schedule/status')) {
          try {
            const data = await readBody(request)
            const result = pathname === '/course' ? course.save(data, method === 'PUT')
              : pathname === '/schedule/status' ? schedules.status(data) : schedules.save(data, method === 'PUT')
            return respond(response, result.code, result.msg, result.data)
          } catch {
            return respond(response, 1003, '请求参数有误。', null)
          }
        }
        return respond(response, 1003, 'Mock 未提供该接口。', null)
      })
    },
  }
}

function shanghaiDateTime(timestamp: number): string {
  return new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Asia/Shanghai', dateStyle: 'short', timeStyle: 'medium',
  }).format(timestamp)
}
