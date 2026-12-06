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
