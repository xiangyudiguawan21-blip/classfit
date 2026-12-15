import type { CancelRule, MemberRow, RuleListing } from '../src/api/governance'

const timeInShanghai = () => new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai', dateStyle: 'short', timeStyle: 'medium',
}).format(Date.now())

const failure = (msg: string, code = 1003) => ({ code, msg, data: null })
const success = <T>(data: T) => ({ code: 0, msg: 'ok', data })

export function mockGovernance() {
  let rules: RuleListing = {
    list: [
      { id: '1847362910283749901', name: '提前一天免费取消', hoursBefore: 24, feeRatio: 0, enabled: true, deductCredits: false, sort: 1 },
      { id: '1847362910283749902', name: '开课前 12 小时取消', hoursBefore: 12, feeRatio: 0.3, enabled: true, deductCredits: false, sort: 2 },
      { id: '1847362910283749903', name: '临近开课取消', hoursBefore: 0, feeRatio: 0.5, enabled: true, deductCredits: false, sort: 3 },
    ],
    updatedAt: timeInShanghai(),
  }
  let nextId = 1847362910283749910n
  const accounts: MemberRow[] = Array.from({ length: 13 }, (_, index) => ({
    id: (1847362910283746301n + BigInt(index)).toString(),
    nickname: index === 0 ? '批次5专用会员' : 'Mock 会员 ' + (index + 1),
    phone: '138****' + String(8001 + index),
    status: index === 1 ? 0 : 1,
    role: 0,
    creditScore: index === 2 ? 90 : 100,
    freezeUntil: null,
    bookingCount: index,
    noShowCount: index === 2 ? 1 : 0,
  }))
  accounts.push({ ...accounts[0], id: '1847362910283746401', nickname: 'Mock 教练', phone: '139****8001', role: 1 })
  accounts.push({ ...accounts[0], id: '1847362910283746001', nickname: 'Mock 管理员', phone: '188****0001', role: 2 })

  return {
    rules: () => success(rules),
    replace(body: Record<string, unknown>) {
      if (!Array.isArray(body.rules) || body.rules.length < 1 || body.rules.length > 10) return failure('请保留 1 至 10 条规则。')
      const inputs = body.rules as CancelRule[]
      if (inputs.some((rule) => !rule || typeof rule.name !== 'string' || !rule.name.trim() || rule.name.length > 50 ||
        !Number.isInteger(rule.hoursBefore) || rule.hoursBefore < 0 || rule.hoursBefore > 168 ||
        !Number.isInteger(rule.sort) || rule.sort < 1 || rule.sort > 10 ||
        !Number.isFinite(rule.feeRatio) || rule.feeRatio < 0 || rule.feeRatio > 1 ||
        rule.feeRatio !== Math.round(rule.feeRatio * 100) / 100 ||
        typeof rule.deductCredits !== 'boolean' || typeof rule.enabled !== 'boolean')) return failure('规则格式有误。')
      if (new Set(inputs.map((rule) => rule.hoursBefore)).size !== inputs.length) return failure('距开课小时数不能重复。')
      if (!inputs.some((rule) => rule.hoursBefore === 0 && rule.enabled)) return failure('必须保留一条启用的 0 小时兜底规则。')
      const ids = inputs.flatMap((rule) => rule.id === undefined ? [] : [rule.id])
      if (new Set(ids).size !== ids.length || ids.some((id) => !rules.list.some((rule) => rule.id === id))) return failure('规则 ID 无效。')
      const retained = new Set(ids)
      const list = inputs.map((rule) => {
        const equivalent = rule.id === undefined && rules.list.find((current) => !retained.has(current.id) &&
          current.name === rule.name.trim() && current.hoursBefore === rule.hoursBefore && current.feeRatio === rule.feeRatio &&
          current.sort === rule.sort && current.enabled === rule.enabled && current.deductCredits === rule.deductCredits)
        const id = rule.id ?? (equivalent ? equivalent.id : String(nextId++))
        retained.add(id)
        return { ...rule, id, name: rule.name.trim() }
      }).sort((a, b) => b.hoursBefore - a.hoursBefore)
      const changed = list.length !== rules.list.length || list.some((rule, index) =>
        Object.entries(rule).some(([key, value]) => value !== rules.list[index][key as keyof CancelRule]))
      if (changed) rules = { list, updatedAt: timeInShanghai() }
      return success({ saved: rules.list.length, enabledCount: rules.list.filter((rule) => rule.enabled).length, effectiveTime: rules.updatedAt })
    },
    page(query: URLSearchParams) {
      const keyword = query.get('keyword')?.toLowerCase()
      const role = query.get('role')
      const status = query.get('status')
      const page = Number(query.get('page') ?? 1)
      const size = Number(query.get('pageSize') ?? 10)
      const rows = accounts.filter((row) =>
        (role === null ? row.role !== 2 : String(row.role) === role)
        && (status === null || String(row.status) === status)
        && (!keyword || row.nickname?.toLowerCase().includes(keyword) || row.phone?.includes(keyword) || row.phone?.replace('****', '0000').includes(keyword)))
      return success({ records: rows.slice((page - 1) * size, page * size), total: rows.length, pages: Math.ceil(rows.length / size) })
    },
    status(body: Record<string, unknown>) {
      const row = accounts.find((account) => account.id === body.id)
      if (!row) return failure('用户不存在。')
      if (row.role === 2) return failure('不可操作管理员账号。', 1002)
      if ((body.status !== 0 && body.status !== 1) || typeof body.reason !== 'string' || !body.reason.trim() || body.reason.length > 200) {
        return failure('请提交有效状态及原因。')
      }
      if (body.freezeUntil !== undefined && body.freezeUntil !== null &&
        (body.status !== 1 || typeof body.freezeUntil !== 'string' ||
          !((Date.parse(body.freezeUntil.replace(' ', 'T') + '+08:00')) > Date.now()))) return failure('冻结截止必须晚于当前时间，且账号须为正常。')
      row.status = body.status
      if (body.freezeUntil === null || typeof body.freezeUntil === 'string') row.freezeUntil = body.freezeUntil
      return success({ id: row.id, status: row.status, freezeUntil: row.freezeUntil, creditScore: row.creditScore })
    },
  }
}
