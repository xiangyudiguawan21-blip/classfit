import axios, { type AxiosRequestConfig } from 'axios'
import type { ApiEnvelope } from './types'

export class ApiError extends Error {
  constructor(public readonly code: number, message: string) {
    super(message)
  }
}

export const permissionError = '权限不足，无法访问此功能。'
export const expiredMessage = '登录已失效，请重新登录。'

export function errorMessage(error: unknown): string {
  if (error instanceof ApiError) return error.message
  if (axios.isAxiosError(error)) return '请求失败，请检查服务连接后重试。'
  return '暂时无法完成操作，请重试。'
}

const client = axios.create({
  baseURL: import.meta.env.DEV ? '/dev-api' : '',
  timeout: 12_000,
})

let onExpired: (token: string) => void = () => {}

export function handleSessionExpiry(handler: (token: string) => void) {
  onExpired = handler
}

client.interceptors.response.use((response) => {
  const result = response.data as Partial<ApiEnvelope<unknown>> | null
  if (result?.code === 0) return response
  if (typeof result?.code !== 'number') {
    throw new ApiError(-1, '服务响应格式异常，请确认后端连接。')
  }
  if (result.code === 1001) {
    const authorization = response.config.headers.get('Authorization')
    if (typeof authorization === 'string' && authorization.startsWith('Bearer ')) {
      onExpired(authorization.slice('Bearer '.length))
    }
    throw new ApiError(1001, expiredMessage)
  }
  if (result.code === 1002) throw new ApiError(1002, permissionError)
  throw new ApiError(result.code, result.msg || '操作失败，请重试。')
})

export async function request<T>(config: AxiosRequestConfig, token?: string): Promise<T> {
  const response = await client.request<ApiEnvelope<T>>({
    ...config,
    headers: token ? { ...config.headers, Authorization: 'Bearer ' + token } : config.headers,
  })
  return response.data.data
}
