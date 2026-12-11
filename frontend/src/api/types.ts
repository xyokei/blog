/**
 * 后端响应类型。目前手写,字段与 backend 的响应记录一一对应。
 * 后端导出 backend/openapi.json 之后,可改用 `npm run gen:api` 生成 schema.d.ts 并从中派生。
 */

export type Lang = 'zh' | 'ja' | 'en'
export type EntryType = 'article' | 'note' | 'gallery' | 'milestone' | 'demo'
export type DatePrecision = 'day' | 'month' | 'year'

export interface TagView {
  key: string
  label: string
}

export interface MediaView {
  id: string
  type: 'image' | 'video'
  url: string
  /** 非空表示 url 是有时效的签名链接 */
  urlExpiresAt: string | null
  width: number | null
  height: number | null
  mime: string
  originalName: string
  caption: string | null
  role: 'item' | 'cover' | 'screenshot'
}

export interface EntrySummary {
  slug: string
  type: EntryType
  /** 按精度输出:YYYY、YYYY-MM 或 YYYY-MM-DD */
  occurredAt: string
  datePrecision: DatePrecision
  status: 'draft' | 'published'
  visibility: string
  /** 实际返回的语言;请求的语言不存在时为原文并且 fallback 为 true */
  lang: Lang
  fallback: boolean
  title: string
  summary: string | null
  tags: TagView[]
  cover: MediaView | null
  demoUrl: string | null
}

export interface DemoView {
  url: string
  screenshot: MediaView | null
}

export interface EntryDetail {
  slug: string
  type: EntryType
  occurredAt: string
  datePrecision: DatePrecision
  status: 'draft' | 'published'
  visibility: string
  lang: Lang
  fallback: boolean
  availableLanguages: Lang[]
  title: string
  summary: string | null
  body: string | null
  tags: TagView[]
  cover: MediaView | null
  media: MediaView[]
  demo: DemoView | null
  publishedAt: string | null
}

export interface PageResponse<T> {
  items: T[]
  nextCursor: string | null
}

export interface TagItem {
  key: string
  label: string
  count: number
}

export interface LoginResponse {
  token: string
  expiresAt: string
}

export interface MediaUrl {
  url: string
  expiresAt: string | null
}
