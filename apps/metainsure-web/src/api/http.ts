export class ApiError extends Error {
  constructor(message: string, readonly status: number, readonly traceId?: string) {
    super(message)
  }
}

export async function request<T>(path: string, init?: RequestInit): Promise<{ data: T; traceId?: string }> {
  // 同时处理网关 HTTP 错误和服务端业务错误，保留 Trace ID 供排查。
  const res = await fetch('/api/v1/' + path, { cache: 'no-store', ...init })
  const body = await res.json().catch(() => null)
  const traceId = res.headers.get('X-Trace-Id') || body?.traceId
  if (!res.ok || body?.code !== 0) {
    throw new ApiError(body?.message || `服务暂时无法响应（HTTP ${res.status}）`, res.status, traceId)
  }
  return { data: body.data, traceId }
}

export function post<T>(path: string, body: object, signal?: AbortSignal) {
  return request<T>(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
    signal,
  })
}

export function explain(error: unknown) {
  if (error instanceof ApiError) return error.message + (error.traceId ? ' · Trace ID ' + error.traceId : '')
  return error instanceof TypeError
    ? '无法连接后端服务，请检查服务状态后刷新。'
    : error instanceof Error
      ? error.message
      : '请求失败，请重试。'
}
