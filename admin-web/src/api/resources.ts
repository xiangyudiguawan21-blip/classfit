import { request } from './client'
import type { Page } from './courses'

export type Resource = 'venue' | 'coach'
export type ActiveStatus = 0 | 1

export interface ResourceRow {
  id: string
  status: ActiveStatus
  scheduleCount: number
  // Venue page
  name?: string
  city?: string
  district?: string | null
  address?: string
  businessHours?: string | null
  courseCount?: number
  // Coach page
  realName?: string
  userId?: string
  gender?: number | null
  avatarUrl?: string | null
  years?: number | null
  specialties?: string | null
  rating?: number | null
  phone?: string | null
}

interface SavedResource {
  id: string
  userId?: string
  initialPassword?: string | null
}

interface StatusResult {
  id: string
  status: ActiveStatus
  affectedSchedules: number
}

export type ResourcePayload = Record<string, string | number>

export function resourcesApi(resource: Resource) {
  const url = '/admin/' + resource
  return {
    page: (token: string, params: ResourcePayload, signal: AbortSignal) =>
      request<Page<ResourceRow>>({ url: url + '/page', params, signal }, token),
    create: (token: string, data: ResourcePayload) =>
      request<SavedResource>({ url, method: 'POST', data }, token),
    update: (token: string, id: string, data: ResourcePayload) =>
      request<null>({ url, method: 'PUT', data: { ...data, id } }, token),
    status: (token: string, id: string, status: ActiveStatus, reason: string) =>
      request<StatusResult>({
        url: url + '/status', method: 'PUT', data: { id, status, ...(reason ? { reason } : {}) },
      }, token),
  }
}
