/** 唯一发出 HTTP 请求的模块。展示组件不得直接使用 fetch。 */

export interface ProblemError {
  field: string
  message: string
}

/** 后端 RFC 7807 响应,或 Gateway 的非 JSON 响应(429/403/502 等)按状态码生成的通用错误。 */
export class ApiError extends Error {
  readonly status: number
  readonly errors: ProblemError[]
  readonly retryAfter: number | null

  constructor(status: number, message: string, errors: ProblemError[] = [], retryAfter: number | null = null) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.errors = errors
    this.retryAfter = retryAfter
  }

  get isNotFound(): boolean {
    return this.status === 404
  }
}

type TokenProvider = () => string | null
type UnauthorizedHandler = () => void

let tokenProvider: TokenProvider = () => null
let unauthorizedHandler: UnauthorizedHandler = () => {}

/** 由 auth store 在初始化时注册,避免 api 层反向依赖 stores。 */
export function configureApi(options: { token: TokenProvider; onUnauthorized: UnauthorizedHandler }): void {
  tokenProvider = options.token
  unauthorizedHandler = options.onUnauthorized
}

export type Query = Record<string, string | number | null | undefined>

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'
  query?: Query
  body?: unknown
  signal?: AbortSignal
}

function buildUrl(path: string, query?: Query): string {
  if (!query) return path
  const params = new URLSearchParams()
  for (const [k, v] of Object.entries(query)) {
    if (v !== null && v !== undefined && v !== '') params.set(k, String(v))
  }
  const qs = params.toString()
  return qs ? `${path}?${qs}` : path
}

function genericMessage(status: number): string {
  if (status === 429) return 'Too many requests'
  if (status === 403) return 'Forbidden'
  if (status === 404) return 'Not found'
  if (status >= 500) return 'Server error'
  return `Request failed (${status})`
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const token = tokenProvider()
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (token) headers.Authorization = `Bearer ${token}`
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'

  let response: Response
  try {
    response = await fetch(buildUrl(path, options.query), {
      method: options.method ?? 'GET',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: options.signal,
    })
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new ApiError(0, 'Network error')
  }

  if (response.ok) {
    if (response.status === 204) return undefined as T
    return (await response.json()) as T
  }

  // 带了 token 却收到 401:令牌已失效,交给 auth store 清理
  if (response.status === 401 && token && path !== '/api/auth/login') unauthorizedHandler()

  const retryAfterHeader = response.headers.get('Retry-After')
  const retryAfter = retryAfterHeader ? Number.parseInt(retryAfterHeader, 10) : null
  const contentType = response.headers.get('Content-Type') ?? ''
  if (contentType.includes('json')) {
    try {
      const problem = (await response.json()) as { detail?: string; errors?: ProblemError[] }
      throw new ApiError(response.status, problem.detail ?? genericMessage(response.status), problem.errors ?? [], retryAfter)
    } catch (e) {
      if (e instanceof ApiError) throw e
    }
  }
  throw new ApiError(response.status, genericMessage(response.status), [], retryAfter)
}
