import { request } from './client'
import type { Page } from './courses'
import type { PageParams } from './operations'

export const indexLabels = ['待索引', '索引中', '已索引', '索引失败'] as const
export const indexTones = ['neutral', 'pending', 'good', 'bad'] as const

export interface KnowledgeState {
  id: string
  publishStatus: 0 | 1
  indexStatus: 0 | 1 | 2 | 3
}

export interface KnowledgeRow extends KnowledgeState {
  title: string
  category: string | null
  summary: string | null
  source: string | null
  indexFailReason: string | null
}

interface DocumentFields {
  title?: string
  category?: string
  summary?: string
  source?: string
  content?: string
  tags?: string[]
}

interface ImportResult {
  batchId: string
  total: number
  accepted: number
  rejected: number
  tasks: { docId: string; indexStatus: KnowledgeState['indexStatus'] }[]
  failures: { source: string; code: number; message: string }[]
}

export const knowledgeApi = {
  page: (token: string, params: PageParams, signal?: AbortSignal) =>
    request<Page<KnowledgeRow>>({ url: '/admin/knowledge/page', params, signal }, token),
  create: (token: string, data: DocumentFields) =>
    request<KnowledgeState>({ method: 'POST', url: '/admin/knowledge', data: { ...data, publishStatus: 0 } }, token),
  edit: (token: string, data: DocumentFields & { id: string }) =>
    request<KnowledgeState & { reindexed: boolean }>({ method: 'PUT', url: '/admin/knowledge', data }, token),
  status: (token: string, data: { id: string; publishStatus: 0 | 1; reason?: string }) =>
    request<KnowledgeState & { searchable: boolean }>({ method: 'PUT', url: '/admin/knowledge/status', data }, token),
  retry: (token: string, id: string) =>
    request<KnowledgeState>({ method: 'POST', url: '/admin/knowledge/' + id + '/retry-index' }, token),
  import: (token: string, data: FormData, remote: boolean, signal: AbortSignal) =>
    request<ImportResult>({ method: 'POST', url: '/admin/knowledge/import', data, signal, timeout: remote ? 0 : 60000 }, token),
}

export interface RiskRow {
  id: string
  userId: string | null
  nickname: string | null
  deviceId: string | null
  ip: string | null
  action: string
  hitRule: string
  level: 1 | 2 | 3
  requestPath: string | null
  createTime: string
  frozen: boolean | null
  freezeUntil: string | null
}

export const riskPage = (token: string, params: PageParams, signal: AbortSignal) =>
  request<Page<RiskRow>>({ url: '/admin/risk/list', params, signal }, token)
