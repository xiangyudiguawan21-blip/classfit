import { Calendar, House, Wallet } from '@element-plus/icons-vue'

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
    entries: [{ name: 'bookings', label: '预约查询', permission: 'booking' }],
  },
] as const
