import { post, request } from './http'
import type { FormMeta, InsureOrder, QuoteResult } from '../types/domain'

export const insureApi = {
  form: (code: string, terminal: string, signal: AbortSignal) =>
    request<FormMeta>('insure/products/' + encodeURIComponent(code) + '/form?' + new URLSearchParams({ terminal }), {
      signal,
    }),
  quote: (body: object, signal: AbortSignal) => post<QuoteResult>('insure/quote', body, signal),
  createOrder: (body: object) => post<InsureOrder>('insure/orders', body),
  order: (orderNo: string, signal: AbortSignal) =>
    request<InsureOrder>('insure/orders/' + encodeURIComponent(orderNo), { signal }),
}
