import { post, request } from './http'
import type { Channel, PaymentOrder } from '../types/domain'

export const paymentApi = {
  bind: (userId: string, bankCode: string, cardNo: string) =>
    post<{ agreementNo: string }>('pay/bank/bind', { userId, bankCode, cardNo }),
  pay: (bizOrderNo: string, channelCode: Channel, agreementNo?: string) =>
    post<PaymentOrder>('pay/unified', { bizOrderNo, channelCode, agreementNo }),
  payment: (orderNo: string, signal: AbortSignal) =>
    request<PaymentOrder>('pay/orders/' + encodeURIComponent(orderNo), { signal }),
}
