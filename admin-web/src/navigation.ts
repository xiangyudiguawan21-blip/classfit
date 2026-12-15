import { Calendar, Document, House, User, Wallet, Warning } from '@element-plus/icons-vue'

export const navigation = [
  {
    label: '概览',
    icon: House,
    entries: [{ name: 'dashboard', label: '概览看板', permission: 'dashboard' }],
  },
  {
    label: '教务',
    icon: Calendar,
    entries: [
      { name: 'venues', label: '场馆管理', permission: 'venue' },
      { name: 'coaches', label: '教练管理', permission: 'coach' },
      { name: 'courses', label: '课程管理', permission: 'course' }, { name: 'course-audit', label: '课程审核', permission: 'course' }, { name: 'schedules', label: '场次管理', permission: 'schedule' },
    ],
  },
  {
    label: '交易售后',
    icon: Wallet,
    entries: [
      { name: 'bookings', label: '预约查询', permission: 'booking' },
      { name: 'cancel-rules', label: '取消规则管理', permission: 'cancel-rule' },
    ],
  },
  {
    label: '会员运营',
    icon: User,
    entries: [
      { name: 'members', label: '会员治理', permission: 'user' },
      { name: 'coupons', label: '优惠券运营', permission: 'coupon' },
      { name: 'points-goods', label: '积分商品', permission: 'points' },
    ],
  },
  {
    label: '内容',
    icon: Document,
    entries: [{ name: 'reviews', label: '评价审核', permission: 'review' }, { name: 'knowledge', label: '知识库', permission: 'knowledge' }],
  },
  { label: '风控', icon: Warning, entries: [{ name: 'risk', label: '风险记录', permission: 'risk' }] },
] as const
