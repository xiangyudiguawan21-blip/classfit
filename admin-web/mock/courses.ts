import type { ApiEnvelope } from '../src/api/types'
import type { AuditRecord, AuditStatus, Page } from '../src/api/courses'
import { todayInShanghai } from '../src/date'

const createFixture = (index: number, name: string, auditStatus: AuditStatus, published = false): AuditRecord => ({
  id: '1847362910283746' + String(index).padStart(3, '0'),
  name, auditStatus, status: published ? 1 : 0, version: 1,
  calories: 220, coverUrl: '',
  type: 4, difficulty: 1, durationMinutes: 45,
  coachId: '1847362910283746401', coachName: 'Mock 教练',
  auditRemark: auditStatus === 3 ? '请补充课程的适合人群及训练前注意事项。' : '',
  description: '面向初学者的体能训练，包含热身、主要训练及放松。',
  submitTime: null, auditTime: null, publishTime: null,
})

const success = <T>(data: T): ApiEnvelope<T> => ({ code: 0, msg: 'ok', data })
const failure = (code: number, msg: string): ApiEnvelope<null> => ({ code, msg, data: null })

export function mockCourses() {
  const records = [
    createFixture(101, '体能进阶 · 核心稳定、基础力量与运动表现提升全程指导课程', 1),
    createFixture(102, '体能基础', 2, true),
    createFixture(103, '核心塑形', 3),
    createFixture(104, '初级力量草稿', 0),
    createFixture(105, '低冲击全身训练', 2),
    ...Array.from({ length: 8 }, (_, index) => createFixture(106 + index, '基础力量练习 ' + (index + 1), 2, true)),
  ]

  let sequence = 200

  function readPage(query: URLSearchParams, audit: boolean): Page<AuditRecord> {
    const term = query.get('keyword')?.toLowerCase() ?? ''
    const auditStatus = query.get('auditStatus') ?? (audit ? '1' : null)
    const publishStatus = query.get('status')
    const filtered = records.filter((course) =>
      course.name.toLowerCase().includes(term)
      && (auditStatus === null || String(course.auditStatus) === auditStatus)
      && (publishStatus === null || String(course.status) === publishStatus),
    )
    const page = Number(query.get('page') ?? '1')
    const size = Number(query.get('pageSize') ?? '10')
    return { total: filtered.length, pages: Math.ceil(filtered.length / size), records: filtered.slice((page - 1) * size, page * size) }
  }

  return {
    find: (id: string) => records.find((record) => record.id === id),
    list(query: URLSearchParams, audit: boolean) {
      const result = readPage(query, audit)
      if (audit) return success(result)
      return success({
        ...result,
        records: result.records.map(({ calories: _calories, coverUrl: _cover, description: _description, ...record }) => record),
      })
    },
    save(data: Record<string, unknown>, edit: boolean) {
      const course = edit ? records.find((record) => record.id === data.id) : createFixture(++sequence, '', 2)
      if (!course) return failure(1003, '课程不存在。')
      if (edit && course.version !== data.version) return failure(1208, '课程版本已变化。')
      const name = typeof data.name === 'string' ? data.name.trim() : course.name
      if (!name || records.some((record) => record.id !== course.id && record.name === name)) {
        return failure(1003, '请输入唯一的课程名称。')
      }
      course.name = name
      if (typeof data.type === 'number') course.type = data.type
      if (typeof data.difficulty === 'number') course.difficulty = data.difficulty
      if (typeof data.durationMinutes === 'number') course.durationMinutes = data.durationMinutes
      if (typeof data.calories === 'number') course.calories = data.calories
      if (typeof data.coverUrl === 'string') course.coverUrl = data.coverUrl
      if (typeof data.description === 'string') course.description = data.description
      if (edit) {
        course.version++
        return success({ id: course.id, version: course.version })
      }
      course.version = 0
      course.coachId = '0'
      course.coachName = null
      records.unshift(course)
      return success({ id: course.id, status: course.status, auditStatus: course.auditStatus })
    },
    audit(data: Record<string, unknown>) {
      const course = records.find((record) => record.id === data.courseId)
      if (!course) return failure(1003, '课程不存在。')
      if (course.auditStatus !== 1) return failure(1601, '当前课程状态不允许审核。')
      if (course.version !== data.version) return failure(1208, '课程版本已变更。')
      const remark = typeof data.remark === 'string' ? data.remark.trim() : ''
      if ((data.auditStatus !== 2 && data.auditStatus !== 3) || (data.auditStatus === 3 && !remark)) {
        return failure(1003, '请确认审核结果并填写必要的审核意见。')
      }
      course.auditStatus = data.auditStatus
      course.auditRemark = remark
      course.status = 0
      course.auditTime = todayInShanghai() + ' 10:00:00'
      course.version++
      return success({
        courseId: course.id, auditStatus: course.auditStatus, status: course.status,
        auditRemark: remark, auditTime: course.auditTime, publishTime: null, version: course.version,
      })
    },
    publish(data: Record<string, unknown>) {
      const course = records.find((record) => record.id === data.id)
      if (!course || (data.status !== 0 && data.status !== 1)) return failure(1003, '课程或上下架状态无效。')
      if (data.status === 1 && course.auditStatus !== 2) return failure(1602, '课程审核通过后方可上架。')
      const affectedSchedules = course.status === 1 && data.status === 0 && course.id.endsWith('102') ? 2 : 0
      course.status = data.status
      if (course.status === 1) course.publishTime ??= todayInShanghai() + ' 11:00:00'
      return success({ id: course.id, status: course.status, affectedSchedules })
    },
  }
}
