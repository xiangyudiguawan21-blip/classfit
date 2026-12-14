import { ApiError, request } from './api/client'

export const scheduledTime = (value: string) => {
  const apiValue = value.replace('T', ' ')
  return apiValue.length === 16 ? apiValue + ':00' : apiValue
}

export function shanghaiEpoch(value: string): number {
  if (!/^\d{4}-\d{2}-\d{2}[ T]\d{2}:\d{2}:\d{2}$/.test(value)) return NaN
  return Date.parse(value.replace(' ', 'T') + '+08:00')
}

export async function readServerTime(signal?: AbortSignal) {
  const data = await request<{ timestamp?: number | string; serverTime: string }>({ url: '/common/time', signal })
  const millis = data.timestamp == null ? shanghaiEpoch(data.serverTime) : Number(data.timestamp)
  if (!Number.isFinite(millis) || millis <= 0) throw new ApiError(-1, '服务端时间格式异常，请重试。')
  return { millis, sampledAt: performance.now() }
}
