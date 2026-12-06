import { request } from './http'
import type { Active, Version } from '../types/domain'

export const productApi = {
  active: (code: string, signal: AbortSignal) =>
    request<Active>('products/' + encodeURIComponent(code) + '/active', { signal }),
  versions: (code: string, signal: AbortSignal) =>
    request<Version[]>('products/' + encodeURIComponent(code) + '/versions', { signal }),
  publish: (body: string) =>
    request<Version>('products/configs/publish', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body,
    }),
  rollback: (code: string, version: number) =>
    request<Version>('products/' + encodeURIComponent(code) + '/rollback/' + version, { method: 'POST' }),
}
