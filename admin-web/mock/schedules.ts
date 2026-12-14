import type { ApiEnvelope } from '../src/api/types'
import type { ScheduleRow, ScheduleStatus } from '../src/api/schedules'

const good = <T>(data: T): ApiEnvelope<T> => ({ code: 0, msg: 'ok', data })
const bad = (code: number, msg: string): ApiEnvelope<null> => ({ code, msg, data: null })
const timezone = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai', dateStyle: 'short', timeStyle: 'medium',
})
const timeString = (value: number) => timezone.format(value).replace('T', ' ')
const epoch = (value: string) => Date.parse(value.replace(' ', 'T') + '+08:00')
type Venue = { id: string; name: string; city: string; address: string; status: number; courseCount: number }
type Coach = { id: string; realName: string; userId: string; status: number; rating: number; phone?: string }

export function mockScheduleClock() {
  const timestamp = Date.now()
  return good({ timestamp, serverTime: timeString(timestamp), timezone: 'Asia/Shanghai' })
}

function page<T>(all: T[], qs: URLSearchParams) {
  const number = Number(qs.get('page') ?? 1)
  const size = Number(qs.get('pageSize') ?? 10)
  return good({ total: all.length, pages: Math.ceil(all.length / size), records: all.slice((number - 1) * size, number * size) })
}

export function mockSchedules(findCourse: (id: string) => { name: string; status: number; auditStatus: number } | undefined) {
  const venues: Venue[] = [
    { id: '1847362910283746501', name: '滨江场馆', city: '杭州', address: '滨江路 20 号', status: 1, courseCount: 1 },
    ...Array.from({ length: 11 }, (_, index) => ({
      id: '18473629102837465' + (index + 2).toString().padStart(2, '0'),
      name: index === 0 ? '城西场馆（停业）' : 'ClassFit 城市综合训练示范场馆 ' + index,
      city: index % 2 ? '宁波' : '杭州', address: '演示地址', status: index === 0 ? 0 : 1, courseCount: 0,
    })),
  ]
  const coaches: Coach[] = [
    { id: '1847362910283746401', realName: 'Mock 教练', userId: '1847362910283746301', phone: '18800001234', status: 1, rating: 4.9 },
    { id: '1847362910283746402', realName: 'Mock 停用教练', userId: '1847362910283746302', phone: '18800001235', status: 0, rating: 5 },
  ]
  const hour = 3_600_000
  const now = Date.now()
  const idPrefix = '1847362910283746'
  const fixtures: ScheduleRow[] = ([4, 3, 2, 1, 0] as const).map((status, index) => {
    const when = status === 3 ? now - 2 * hour : now + (index + 1) * 2 * hour
    return {
      id: idPrefix + String(701 + index), status, version: 1,
      venueId: venues[0].id, venueName: venues[0].name,
      courseId: '1847362910283746102', courseName: '体能基础',
      coachId: coaches[0].id, coachName: coaches[0].realName,
      startTime: timeString(when), endTime: timeString(when + hour), saleTime: timeString(when - hour),
      capacity: 20, bookedCount: status === 2 ? 20 : status === 1 ? 2 : 0,
      waitlistCount: status === 2 ? 1 : 0, price: 49,
    }
  })
  const pending = new Map([[fixtures[3].id, now + 15 * 60_000]])
  let lastId = 705

  function lookup(kind: 'venue' | 'coach', query: URLSearchParams) {
    const keyword = (query.get('keyword') || '').toLowerCase()
    const status = query.get('status')
    const city = query.get('city')
    const items = kind === 'venue'
      ? venues.filter(row => (!city || row.city === city) && [row.name, row.address].some(value => value.toLowerCase().includes(keyword)))
      : coaches.filter(row => [row.realName, row.phone || ''].some(value => value.toLowerCase().includes(keyword)))
    const records = items.filter(item => status == null || String(item.status) === status).map(item => {
      const id = item.id
      const scheduleCount = fixtures.filter(row => row.status < 3 && (kind === 'venue' ? row.venueId : row.coachId) === id
        && epoch(row.startTime) > Date.now() && epoch(row.startTime) <= Date.now() + 7 * 24 * hour).length
      const { password, initialPassword, phone, ...record } = item as typeof item & { password?: string; initialPassword?: string; phone?: string }
      const shownPhone = kind === 'coach' && phone ? phone.slice(0, 3) + '****' + phone.slice(-4) : phone
      const { longitude, latitude, coverUrl, description, intro, ...summary } = record as typeof record & {
        longitude?: number; latitude?: number; coverUrl?: string; description?: string; intro?: string
      }
      return { ...summary, ...(shownPhone ? { phone: shownPhone } : {}), scheduleCount }
    })
    return page(records, query)
  }

  let resourceId = 0

  function saveResource(kind: 'venue' | 'coach', data: Record<string, unknown>, method: string) {
    const items = kind === 'venue' ? venues : coaches
    const existing = items.find(row => row.id === data.id)
    if (method === 'PUT' && !existing) return bad(1003, '记录不存在。')
    const name = kind === 'venue' ? data.name : data.realName
    if (kind === 'venue' && name && venues.some(row => row !== existing && row.name === name)) return bad(1003, '场馆名称已存在。')
    if (kind === 'coach' && !existing && coaches.some(row =>
      (data.phone && row.phone === data.phone) || (data.userId && row.userId === data.userId))) return bad(1003, '账号已关联教练。')

    const { password, ...details } = data
    if (existing) {
      Object.assign(existing, details)
      return good(null)
    }

    const id = '1847362910283800' + String(++resourceId).padStart(3, '0')
    if (kind === 'venue') venues.unshift({ courseCount: 0, ...details, id } as Venue)
    else coaches.unshift({ rating: 5, userId: '1847362910283810' + String(resourceId).padStart(3, '0'), ...details, id } as Coach)
    return good({ id, ...(kind === 'coach' && !data.userId ? { initialPassword: password || 'MockExample123' } : {}) })
  }

  function resourceStatus(kind: 'venue' | 'coach', data: Record<string, unknown>) {
    const item = (kind === 'venue' ? venues : coaches).find(row => row.id === data.id)
    if (!item || (data.status !== 0 && data.status !== 1)) return bad(1003, '记录或状态无效。')
    let affectedSchedules = 0
    if (item.status !== data.status && data.status === 0) {
      for (const row of fixtures) {
        const resourceId = kind === 'venue' ? row.venueId : row.coachId
        if (resourceId !== item.id || row.status > 1) continue
        row.status = 4
        affectedSchedules++
      }
    }
    item.status = data.status
    return good({ id: item.id, status: item.status, affectedSchedules })
  }

  function save(data: Record<string, unknown>, edit: boolean) {
    const record = edit ? fixtures.find(({ id }) => id === data.id) : undefined
    if (edit && !record) return bad(1003, '场次不存在。')
    if (record && record.version !== data.version) return bad(1208, '场次版本已变化。')
    if (record && (record.status >= 3 || epoch(record.startTime) <= Date.now())) return bad(1405, '当前场次不可编辑。')
    const candidate = { ...record, ...data } as ScheduleRow
    const venue = venues.find(({ id }) => id === candidate.venueId)
    const coach = coaches.find(({ id }) => id === candidate.coachId)
    const course = findCourse(candidate.courseId)
    if (!course || (!edit && (course.auditStatus !== 2 || course.status !== 1))) return bad(1602, '课程未通过审核或未上架。')
    if (!venue || !coach || (!edit && venue.status !== 1) || coach.status !== 1) return bad(1003, '场馆或教练不可用。')
    if (!(epoch(candidate.saleTime) < epoch(candidate.startTime) && epoch(candidate.startTime) < epoch(candidate.endTime))
      || epoch(candidate.startTime) <= Date.now()) return bad(1003, '请核对场次时间。')
    if (!Number.isInteger(candidate.capacity) || candidate.capacity < Math.max(1, record?.bookedCount ?? 0)
      || candidate.capacity > 200 || !(candidate.price >= 0)) return bad(1003, '请核对场次容量和价格。')
    if (fixtures.some((row) => row.id !== candidate.id && row.status < 3 && row.coachId === coach.id
      && row.startTime < candidate.endTime && row.endTime > candidate.startTime)) return bad(1003, '该教练已有重叠排课。')

    if (!record) {
      const status = candidate.status === 1 || epoch(candidate.saleTime) <= Date.now() ? 1 : 0
      const created = { ...candidate, id: idPrefix + String(++lastId), status, version: 0,
        venueName: venue.name, courseName: course.name, coachName: coach.realName, bookedCount: 0, waitlistCount: 0,
      } as ScheduleRow
      fixtures.unshift(created)
      return good({ id: created.id, status, capacity: created.capacity, price: created.price })
    }

    const oldStartTime = record.startTime
    const rescheduled = oldStartTime !== candidate.startTime
    const deadline = pending.get(record.id)
    const active = deadline !== undefined && deadline > Date.now()
    const tightened = active && epoch(candidate.startTime) < deadline
    if (tightened) pending.set(record.id, epoch(candidate.startTime))
    Object.assign(record, candidate, { version: record.version + 1, coachName: coach.realName })
    return good({ id: record.id, version: record.version, capacity: record.capacity,
      remain: record.capacity - record.bookedCount, redisStockSynced: true, rescheduled,
      ...(rescheduled ? { oldStartTime, newStartTime: record.startTime,
        affectedPendingBookings: active ? 1 : 0, tightenedBookings: tightened ? 1 : 0 } : {}),
    })
  }

  return {
    venues: (query: URLSearchParams) => lookup('venue', query),
    coaches: (query: URLSearchParams) => lookup('coach', query),
    saveResource, resourceStatus,
    list(query: URLSearchParams) {
      const fields = ['venueId', 'coachId', 'courseId', 'status'] as const
      const date = query.get('date')
      return page(fixtures.filter((row) => fields.every((key) => !query.has(key) || String(row[key]) === query.get(key))
        && (!date || row.startTime.slice(0, 10) === date)).sort((a, b) => b.startTime.localeCompare(a.startTime)), query)
    },
    save,
    status(data: Record<string, unknown>) {
      const row = fixtures.find(({ id }) => id === data.id)
      if (!row || (data.status !== 1 && data.status !== 4)) return bad(1003, '场次或目标状态无效。')
      const target: ScheduleStatus = data.status
      const statistics = { affectedBookings: 0, affectedWaitlists: 0, refundAmount: 0 }
      if (row.status !== target) {
        if (row.version !== data.version) return bad(1208, '场次版本已变化。')
        if (target === 4) {
          if (row.status === 3) return bad(1405, '场次已结束。')
          if (typeof data.reason !== 'string' || !data.reason.trim()) return bad(1003, '请填写取消原因。')
          statistics.affectedBookings = row.bookedCount
          statistics.affectedWaitlists = row.waitlistCount
          statistics.refundAmount = row.price * row.bookedCount
          pending.delete(row.id)
          row.bookedCount = row.waitlistCount = 0
        } else if (row.status !== 4 || epoch(row.startTime) <= Date.now()) {
          return bad(1405, '仅尚未开始的已取消场次可恢复。')
        }
        row.version++
        row.status = target
      }
      return good({ id: row.id, status: row.status, version: row.version, ...statistics })
    },
  }
}
