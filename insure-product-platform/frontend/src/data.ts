import medicalSample from '../../scripts/samples/prod_med_std_001.json'
import accidentSample from '../../scripts/samples/prod_acc_spc_002.json'

export interface Product {
  productCode: string
  productName: string
}

export interface Config extends Product {
  version?: number
  uiFields: {
    fieldKey: string
    label: string
    componentType: string
    required?: boolean
    terminals?: string[]
  }[]
  validators?: { fieldKey: string; ruleType: string; errorMsg: string }[]
  rateConfig: { formula: string; defaultRate?: number; baseFactorTable?: unknown }
  downstreamMapping?: Record<string, Record<string, string>>
  customExtHooks?: string[]
}

export interface Active {
  productCode: string
  version: number
  source: string
  config: Config
}

export interface Version extends Product {
  version: number
  status: 'PUBLISHED' | 'ARCHIVED' | 'DRAFT'
  createdAt?: string
  updatedAt?: string
  remark?: string
}

export const samples: Config[] = [medicalSample, accidentSample]
const storageKey = 'insure-factory:products'

// 服务端按编码查询，目录合并仓库样本与当前浏览器打开过的产品。
export function loadProducts(): Product[] {
  let saved: Product[] = []
  try {
    const value: unknown = JSON.parse(localStorage.getItem(storageKey) || '[]')
    if (Array.isArray(value)) saved = value.filter(p => p && typeof p.productCode === 'string' && typeof p.productName === 'string')
  } catch { /* 缓存损坏或浏览器禁用存储时仍展示内置样本。 */ }
  const all = new Map<string, Product>()
  for (const p of [...samples, ...saved]) all.set(p.productCode, { productCode: p.productCode, productName: p.productName })
  return [...all.values()]
}

export function saveProducts(products: Product[]) {
  try { localStorage.setItem(storageKey, JSON.stringify(products)) } catch { /* 存储不可写时继续使用内存目录。 */ }
}

export class ApiError extends Error {
  constructor(message: string, readonly status: number, readonly traceId?: string) { super(message) }
}

async function request<T>(path: string, init?: RequestInit): Promise<{ data: T; traceId?: string }> {
  // 同时处理网关的 HTTP 错误和服务端业务错误，保留 Trace ID 供排查。
  const res = await fetch('/api/v1/products/' + path, { cache: 'no-store', ...init })
  const body = await res.json().catch(() => null)
  const traceId = res.headers.get('X-Trace-Id') || body?.traceId
  if (!res.ok || body?.code !== 0) {
    throw new ApiError(body?.message || `服务暂时无法响应（HTTP ${res.status}）`, res.status, traceId)
  }
  return { data: body.data, traceId }
}

export const api = {
  active: (code: string, signal: AbortSignal) => request<Active>(encodeURIComponent(code) + '/active', { signal }),
  versions: (code: string, signal: AbortSignal) => request<Version[]>(encodeURIComponent(code) + '/versions', { signal }),
  publish: (body: string) => request<Version>('configs/publish', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body }),
  rollback: (code: string, version: number) => request<Version>(encodeURIComponent(code) + '/rollback/' + version, { method: 'POST' }),
}

export function explain(error: unknown) {
  if (error instanceof ApiError) return error.message + (error.traceId ? ' · Trace ID ' + error.traceId : '')
  return error instanceof TypeError ? '无法连接配置服务，请检查服务状态后刷新。' : error instanceof Error ? error.message : '请求失败，请重试。'
}
