import { request } from './client'
import type {
  EntryDetail,
  EntrySummary,
  EntryType,
  Lang,
  LoginResponse,
  MediaUrl,
  PageResponse,
  TagItem,
} from './types'

interface PageParams {
  lang: Lang
  cursor?: string | null
  limit?: number
  signal?: AbortSignal
}

export function fetchTimeline(params: PageParams & { from?: string | null }): Promise<PageResponse<EntrySummary>> {
  return request('/api/timeline', {
    query: { lang: params.lang, from: params.from, cursor: params.cursor, limit: params.limit },
    signal: params.signal,
  })
}

export function fetchEntries(
  params: PageParams & { tag?: string | null; type?: EntryType | null },
): Promise<PageResponse<EntrySummary>> {
  return request('/api/entries', {
    query: { lang: params.lang, tag: params.tag, type: params.type, cursor: params.cursor, limit: params.limit },
    signal: params.signal,
  })
}

export function fetchEntry(slug: string, lang: Lang, signal?: AbortSignal): Promise<EntryDetail> {
  return request(`/api/entries/${encodeURIComponent(slug)}`, { query: { lang }, signal })
}

export function fetchTags(lang: Lang, signal?: AbortSignal): Promise<TagItem[]> {
  return request('/api/tags', { query: { lang }, signal })
}

export function searchEntries(params: PageParams & { q: string }): Promise<PageResponse<EntrySummary>> {
  return request('/api/search', {
    query: { q: params.q, lang: params.lang, cursor: params.cursor, limit: params.limit },
    signal: params.signal,
  })
}

export function login(username: string, password: string): Promise<LoginResponse> {
  return request('/api/auth/login', { method: 'POST', body: { username, password } })
}

export function fetchMediaUrl(mediaId: string, signal?: AbortSignal): Promise<MediaUrl> {
  return request(`/api/media/${encodeURIComponent(mediaId)}/url`, { signal })
}
