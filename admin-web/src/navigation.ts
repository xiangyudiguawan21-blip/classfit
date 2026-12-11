import { Calendar, House } from '@element-plus/icons-vue'

export const navigation = [
  {
    label: '概览',
    icon: House,
    permission: 'dashboard',
    entries: [{ name: 'dashboard', label: '概览看板' }],
  },
  {
    label: '教务',
    icon: Calendar,
    permission: 'course',
    entries: [{ name: 'courses', label: '课程管理' }, { name: 'course-audit', label: '课程审核' }],
  },
] as const
