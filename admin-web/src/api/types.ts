export interface ApiEnvelope<T> {
  code: number
  msg: string
  data: T
}

export interface LoginInput {
  phone: string
  password: string
}

export interface LoginResult {
  adminId: string
  token: string
  nickname: string
  role: number
  terminal: string
  expireTime: string
}

export interface AdminInfo {
  id: string
  phone: string
  nickname: string
  avatarUrl: string
  role: number
  permissions: string[]
  lastLoginTime: string
}

export interface Summary {
  date: string
  bookingCount: number
  checkedInCount: number
  noShowCount: number
  occupancyRate: number
  checkinRate: number
  noShowRate: number
  revenue: number
  newUserCount: number
  activeWaitlistCount: number
  activeGroupBuyCount: number
  pendingReviewCount: number
  pendingRefundCount: number
  capacityTotal: number
  bookedTotal: number
}

export interface TopCourses {
  days: number
  list: {
    rank: number
    courseId: string
    courseName: string
    type: number
    bookingCount: number
    checkedInCount: number
    revenue: number
    avgRating: number
    occupancyRate: number
  }[]
}
