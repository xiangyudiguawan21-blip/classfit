import type { CouponDraft, CouponRow, GoodsDraft, GoodsRow, ReviewRow } from '../src/api/operations'

const success = <T>(data: T) => ({ code: 0, msg: 'ok', data })
const invalid = (msg: string, code = 1003) => ({ code, msg, data: null })
const integer = (input: number, min: number, max: number) => Number.isInteger(input) && input >= min && input <= max
const money = (input: number | undefined, min: number, max = 99999999.99) =>
  input != null && input >= min && input <= max && Math.round(input * 100) / 100 === input
const timestamp = () => new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Shanghai', dateStyle: 'short', timeStyle: 'medium',
}).format(Date.now())

function page<T>(rows: T[], query: URLSearchParams) {
  const size = Number(query.get('pageSize') ?? 10)
  const start = (Number(query.get('page') ?? 1) - 1) * size
  return success({ records: rows.slice(start, start + size), total: rows.length, pages: Math.ceil(rows.length / size) })
}

export function mockOperations() {
  let nextId = 1847362910283750001n
  const coupons: CouponRow[] = [
    { id: '1847362910283746901', name: 'Mock 团课满 30 减 10', type: 1, thresholdAmount: 30, discountAmount: 10,
      discountRatio: null, totalNum: 200, issuedNum: 42, usedNum: 12, remainStock: 158, perUserLimit: 2, validDays: 7, status: 1, version: 0 },
    { id: '1847362910283746902', name: 'Mock 新人 9 折', type: 2, thresholdAmount: 0, discountAmount: null,
      discountRatio: 0.9, totalNum: 100, issuedNum: 100, usedNum: 6, remainStock: 0, perUserLimit: 1, validDays: 30, status: 1, version: 0 },
    { id: '1847362910283746903', name: 'Mock 次卡减 30', type: 3, thresholdAmount: null, discountAmount: 30,
      discountRatio: null, totalNum: 100, issuedNum: 12, usedNum: 2, remainStock: 88, perUserLimit: 1, validDays: 14, status: 0, version: 0 },
  ]
  const goods: GoodsRow[] = [
    { id: '1847362910283747701', name: 'Mock 课程券兑换', costPoints: 200, couponId: coupons[0].id,
      couponName: coupons[0].name, stock: 50, exchangedNum: 18, status: 1 },
    { id: '1847362910283747702', name: 'Mock 已兑完的课程券', costPoints: 50, couponId: coupons[0].id,
      couponName: coupons[0].name, stock: 3, exchangedNum: 3, status: 1 },
    { id: '1847362910283747703', name: 'Mock 已下架课程券', costPoints: 150, couponId: coupons[0].id,
      couponName: coupons[0].name, stock: 12, exchangedNum: 1, status: 0 },
  ]
  const reviews: (ReviewRow & { courseId: string; coachId: string })[] = Array.from({ length: 15 }, (_, index) => ({
    id: String(1847362910283747301n + BigInt(index)),
    bookingId: String(1847362910283746801n + BigInt(index)),
    courseId: '1847362910283746601',
    coachId: '1847362910283746401',
    nickname: '演示学员' + (index + 1),
    courseName: 'Mock 燃脂搏击',
    coachName: 'Mock 李教练',
    rating: index % 5 + 1,
    content: 'Mock 课后评价 ' + (index + 1) + '，教练讲解清楚。',
    tags: ['讲解清楚'],
    status: index < 12 ? 0 : index === 14 ? 2 : 1,
    riskFlag: index === 0,
    createTime: timestamp(),
  }))
  const couponEnds = new Map<string, string>()
  const issuable = (id: unknown) => coupons.find((row) => row.id === id && row.status === 1 && row.remainStock > 0
    && (couponEnds.get(row.id) ?? '9999') > timestamp())
  const matches = (query: URLSearchParams, key: string, value: unknown) => !query.has(key) || query.get(key) === String(value)
  const keyword = (query: URLSearchParams, value: string) => value.toLowerCase().includes((query.get('keyword') ?? '').toLowerCase())

  return {
    couponPage(query: URLSearchParams) {
      return page(coupons.filter((row) => matches(query, 'type', row.type) && matches(query, 'status', row.status) && keyword(query, row.name)), query)
    },
    couponCreate(input: Record<string, unknown>) {
      const data = input as unknown as CouponDraft
      const { type, status, totalNum, perUserLimit, validDays, thresholdAmount, discountAmount, discountRatio, receiveEndTime } = data
      const name = typeof data.name === 'string' ? data.name.trim() : ''
      if (!name || name.length > 50 || coupons.some((row) => row.name === name)) return invalid('券名称无效或重复。')
      if (!integer(type, 1, 3) || !integer(status, 0, 1) || !integer(totalNum, 1, 100000) ||
        !integer(perUserLimit, 1, 10) || !integer(validDays, 1, 365)) return invalid('券模板参数无效。')
      if ((type !== 3 && !money(thresholdAmount, 0)) || (type !== 2 && !money(discountAmount, 0.01)) ||
        (type === 2 && !money(discountRatio, 0.01, 0.99))) return invalid('券类型与优惠金额参数不匹配。')
      if (receiveEndTime && receiveEndTime <= timestamp()) return invalid('领取截止时间必须晚于当前时间。')
      const id = String(nextId++)
      if (receiveEndTime) couponEnds.set(id, receiveEndTime)
      coupons.unshift({ id, name, type, status, totalNum, perUserLimit, validDays, issuedNum: 0, usedNum: 0,
        remainStock: totalNum, version: 0, thresholdAmount: thresholdAmount ?? 0,
        discountAmount: discountAmount ?? null, discountRatio: discountRatio ?? null })
      return success({ id, name, redisStockInit: status === 1 })
    },
    couponStatus(input: Record<string, unknown>) {
      const row = coupons.find((item) => item.id === input.id)
      if (!row || (input.status !== 0 && input.status !== 1)) return invalid('券模板或状态无效。')
      if (input.version !== row.version) return invalid('优惠券已被修改，请刷新后重试。', 1208)
      const changed = row.status !== input.status
      row.status = input.status
      if (changed) row.version++
      return success({ id: row.id, status: row.status, version: row.version, revokedStock: !row.status && changed ? row.remainStock : 0 })
    },
    goodsPage(query: URLSearchParams) {
      return page(goods.filter((row) => matches(query, 'status', row.status) && keyword(query, row.name)), query)
    },
    goodsCreate(input: Record<string, unknown>) {
      const data = input as unknown as GoodsDraft
      const name = typeof data.name === 'string' ? data.name.trim() : ''
      const coupon = issuable(data.couponId)
      if (!coupon) return invalid('关联优惠券不可用。')
      if (!name || name.length > 100 || !integer(data.stock, 0, 100000) ||
        !integer(data.costPoints, 1, 100000) || !integer(data.status, 0, 1)) return invalid('商品参数无效。')
      const { stock, costPoints } = data
      const id = String(nextId++)
      goods.unshift({ ...data, id, name, couponName: coupon.name, exchangedNum: 0 })
      return success({ id, name, costPoints, stock })
    },
    goodsUpdate(input: Record<string, unknown>) {
      const row = goods.find((item) => item.id === input.id)
      if (!row) return invalid('商品不存在。')
      const { stock, status } = input
      if (status !== undefined && status !== 0 && status !== 1) return invalid('商品状态无效。')
      if (stock !== undefined && (typeof stock !== 'number' || !integer(stock, row.exchangedNum, 100000))) return invalid('库存不能小于已兑换数量。')
      if (status === 1 && row.status === 0 && !issuable(row.couponId)) return invalid('关联优惠券不可用。')
      if (typeof stock === 'number') row.stock = stock
      if (status === 0 || status === 1) row.status = status
      return success(null)
    },
    reviewPage(query: URLSearchParams) {
      const status = query.get('status') ?? '0'
      return page(reviews.filter((row) => String(row.status) === status && matches(query, 'courseId', row.courseId)
        && matches(query, 'coachId', row.coachId) && matches(query, 'rating', row.rating) && keyword(query, row.content ?? '')), query)
    },
    reviewStatus(input: Record<string, unknown>) {
      const row = reviews.find((item) => item.id === input.id)
      if (!row || (input.status !== 1 && input.status !== 2)) return invalid('评价不存在或状态无效。')
      if (input.status === 2 && (typeof input.reason !== 'string' || !input.reason.trim() || input.reason.length > 200)) return invalid('隐藏原因必填。')
      row.status = input.status
      return success({ id: row.id, status: row.status })
    },
  }
}
