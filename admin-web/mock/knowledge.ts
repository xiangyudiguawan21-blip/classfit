import type { IncomingMessage } from 'node:http'
import { randomUUID } from 'node:crypto'
import type { KnowledgeRow, RiskRow } from '../src/api/knowledge'

const ok = <T>(data: T) => ({ code: 0, msg: 'ok', data })
const fail = (code: number, msg: string) => ({ code, msg, data: null })

function paginate<T>(rows: T[], query: URLSearchParams) {
  const size = Number(query.get('pageSize') || 10)
  const offset = (Number(query.get('page') || 1) - 1) * size
  return ok({ total: rows.length, pages: Math.ceil(rows.length / size), records: rows.slice(offset, offset + size) })
}

export function mockKnowledge() {
  let sequence = 9102
  const documents: KnowledgeRow[] = [
    { id: '9101', title: 'Mock 热身与护具指南', category: '运动安全', summary: '课前准备', source: 'Mock 示例', publishStatus: 1, indexStatus: 2, indexFailReason: '' },
    { id: '9102', title: 'Mock 索引失败文档', category: '课程指南', summary: '', source: '', publishStatus: 0, indexStatus: 3, indexFailReason: 'Mock 向量服务超时' },
  ]
  const risks: RiskRow[] = Array.from({ length: 13 }, (_, i) => ({
    id: String(9200 + i), userId: '1847362910283746555', nickname: '示例会员',
    deviceId: 'mock-isolated-device-8F2A', ip: '192.0.2.1', action: 'booking',
    hitRule: 'Mock 预约限流', level: i === 0 ? 3 : 2, requestPath: '/booking',
    createTime: '2026-12-15 13:00:00', frozen: i === 0 ? true : null,
    freezeUntil: i === 0 ? '2026-12-16 13:00:00' : null,
  }))

  function enqueue(row: KnowledgeRow, publish = false) {
    row.indexStatus = 1
    row.indexFailReason = ''
    setTimeout(() => {
      row.indexStatus = 2
      if (publish) row.publishStatus = 1
    }, 1200)
  }

  function save(input: Record<string, unknown>, edit = false) {
    const previous = documents.find((row) => row.id === input.id)
    if (edit && !previous) return fail(1003, '知识文档不存在')
    const title = typeof input.title === 'string' ? input.title.trim() : previous?.title
    if (!title || documents.some((row) => row.title === title && row !== previous)) return fail(1003, '知识文档标题为空或重复')
    const row = previous ?? { id: String(++sequence), title, publishStatus: 0, indexStatus: 0, category: '', summary: '', source: '', indexFailReason: '' } satisfies KnowledgeRow
    row.title = title
    for (const key of ['category', 'summary', 'source'] as const) {
      if (typeof input[key] === 'string') row[key] = input[key]
    }
    if (!previous) documents.unshift(row)
    if (!previous || input.content) enqueue(row, input.publishStatus === 1)
    return ok({ ...row, reindexed: Boolean(input.content) })
  }

  return {
    page: (query: URLSearchParams) => paginate(documents.filter((row) => {
      const keyword = query.get('keyword')
      return (!keyword || row.title.includes(keyword) || row.summary?.includes(keyword)) &&
        ['category', 'publishStatus', 'indexStatus'].every((key) => !query.has(key) || query.get(key) === String(row[key as keyof KnowledgeRow]))
    }), query),
    risk: (query: URLSearchParams) => paginate(risks.filter((row) =>
      ['userId', 'deviceId', 'action', 'level'].every((key) => !query.has(key) || query.get(key) === String(row[key as keyof RiskRow])) &&
        row.ip?.startsWith(query.get('ip') ?? '') && row.createTime >= (query.get('startTime') ?? '') &&
        row.createTime <= (query.get('endTime') ?? '9999')), query),
    create: (input: Record<string, unknown>) => save(input),
    edit: (input: Record<string, unknown>) => save(input, true),
    status(input: Record<string, unknown>) {
      const row = documents.find((item) => item.id === input.id)
      if (!row || (input.publishStatus === 1 && row.indexStatus !== 2)) return fail(1003, '发布前须完成索引')
      row.publishStatus = input.publishStatus === 1 ? 1 : 0
      return ok({ ...row, searchable: row.publishStatus === 1 && row.indexStatus === 2 })
    },
    retry(id: string) {
      const row = documents.find((item) => item.id === id)
      if (!row) return fail(1003, '知识文档不存在')
      if (row.indexStatus === 1) return fail(1208, '正在索引中')
      if (row.indexStatus === 2) return fail(1203, '文档已完成索引')
      enqueue(row)
      return ok({ ...row })
    },
    async import(request: IncomingMessage) {
      const chunks: Buffer[] = []
      let size = 0
      for await (const chunk of request) {
        size += chunk.length
        if (size > 11 * 1024 * 1024) return fail(1502, '文件过大')
        chunks.push(chunk)
      }
      const type = request.headers['content-type'] ?? ''
      const form = await new Response(new Uint8Array(Buffer.concat(chunks)), { headers: { 'content-type': type } }).formData()
      const file = form.get('file')
      const urls = [...form.entries()].filter(([key]) => /^urls\[\d+\]$/.test(key)).map(([, value]) => String(value))
      if (file && typeof file !== 'string' && !/\.(md|txt)$/i.test(file.name)) return fail(1502, '仅支持 Markdown/TXT')
      if ((file !== null) === Boolean(urls.length) || urls.length > 20) return fail(1003, '请选择文件或 URL')
      const names = file && typeof file !== 'string' ? [file.name] : urls
      const tasks = []
      const failures = []
      for (const [i, name] of names.entries()) {
        const component = file ? name : new URL(name).pathname.split('/').pop() || ''
        const saved = /\.(md|txt)$/i.test(component) ? save({
          title: component.replace(/\.[^.]+$/, ''), source: file ? name : 'Mock URL ' + (i + 1),
          publishStatus: Number(form.get('defaultPublishStatus')),
        }) : fail(1502, 'Mock 不支持该远程文件格式')
        if (saved.data) tasks.push({ docId: saved.data.id, indexStatus: saved.data.indexStatus })
        else failures.push({ source: file ? name : 'URL ' + (i + 1), code: saved.code, message: saved.msg })
      }
      if (!tasks.length) return fail(failures[0].code, failures[0].message)
      return ok({ batchId: randomUUID(), total: names.length, accepted: tasks.length, rejected: failures.length, tasks, failures })
    },
  }
}
