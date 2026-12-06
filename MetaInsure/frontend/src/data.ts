import medicalSample from '../../scripts/samples/prod_med_std_001.json'
import accidentSample from '../../scripts/samples/prod_acc_spc_002.json'

export interface Product {
  productCode: string
  productName: string
}

export type Scalar = string | number | boolean
export interface UiField {
  fieldKey: string
  label: string
  componentType: string
  required?: boolean
  terminals?: string[]
  options?: { value: Scalar; label: string }[] | null
  displayLabel?: string
  componentId?: string
}

export interface Config extends Product {
  version?: number
  uiFields: UiField[]
  validators?: { fieldKey: string; ruleType: string; errorMsg: string; params?: Record<string, unknown> }[]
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

export interface FormMeta {
  productCode: string
  productName: string
  terminal: string
  configVersion: number
  configSource: string
  uiFields: UiField[]
  validators?: Config['validators']
  appliedHooks: string[]
  customExtHooks: string[]
  traceId: string
  authorizationHint?: string
  amountUnit?: string
  dateFormat?: string
}

export interface QuoteResult {
  productCode: string
  configVersion: number
  configSource: string
  baseRate: number
  rawPremium: number
  finalPremium: number
  executedValidators: string[]
  appliedHooks: string[]
  discounts: { hook: string; multiplier: number; amount: number }[]
  rateDegraded: boolean
  traceId: string
}

export interface InsureOrder {
  orderNo: string
  orderStatus: string
  premium: number
  userId?: string
  productCode?: string
  terminal?: string
  underwriteNo?: string
  policyNo?: string
  payStatus?: string
}
export interface PaymentOrder {
  payNo: string
  payStatus: string
  amount: number
  channelCode?: string
  callbacks?: { verifyStatus: string; handleStatus: string; traceId?: string }[]
}
export type Channel = 'BANK_BIND_PAY' | 'JD_PAY'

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
  const res = await fetch('/api/v1/' + path, { cache: 'no-store', ...init })
  const body = await res.json().catch(() => null)
  const traceId = res.headers.get('X-Trace-Id') || body?.traceId
  if (!res.ok || body?.code !== 0) {
    throw new ApiError(body?.message || `服务暂时无法响应（HTTP ${res.status}）`, res.status, traceId)
  }
  return { data: body.data, traceId }
}

function post<T>(path: string, body: object) {
  return request<T>(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) })
}

export const api = {
  active: (code: string, signal: AbortSignal) => request<Active>('products/' + encodeURIComponent(code) + '/active', { signal }),
  versions: (code: string, signal: AbortSignal) => request<Version[]>('products/' + encodeURIComponent(code) + '/versions', { signal }),
  publish: (body: string) => request<Version>('products/configs/publish', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body }),
  rollback: (code: string, version: number) => request<Version>('products/' + encodeURIComponent(code) + '/rollback/' + version, { method: 'POST' }),
  form: (code: string, terminal: string, signal: AbortSignal) => request<FormMeta>('insure/products/' + encodeURIComponent(code) + '/form?' + new URLSearchParams({ terminal }), { signal }),
  quote: (body: object, signal: AbortSignal) => request<QuoteResult>('insure/quote', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body), signal }),
  createOrder: (body: object) => post<InsureOrder>('insure/orders', body),
  order: (orderNo: string, signal: AbortSignal) => request<InsureOrder>('insure/orders/' + encodeURIComponent(orderNo), { signal }),
  bind: (userId: string, bankCode: string, cardNo: string) => post<{ agreementNo: string }>('pay/bank/bind', { userId, bankCode, cardNo }),
  pay: (bizOrderNo: string, channelCode: Channel, agreementNo?: string) => post<PaymentOrder>('pay/unified', { bizOrderNo, channelCode, agreementNo }),
  payment: (orderNo: string, signal: AbortSignal) => request<PaymentOrder>('pay/orders/' + encodeURIComponent(orderNo), { signal }),
}

export function explain(error: unknown) {
  if (error instanceof ApiError) return error.message + (error.traceId ? ' · Trace ID ' + error.traceId : '')
  return error instanceof TypeError ? '无法连接配置服务，请检查服务状态后刷新。' : error instanceof Error ? error.message : '请求失败，请重试。'
}
