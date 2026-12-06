import type { FormMeta, Scalar, UiField } from '../../types/domain'

export type FormValues = Record<string, string>

const PRIMARY_FIELDS = new Set(['insuredAge', 'insuredGender', 'coverageAmount', 'hasSocialSecurity', 'idCard'])

export function optionsFor(field: UiField, meta: FormMeta) {
  if (field.componentType !== 'SELECT') return []
  const declared = field.options?.filter(
    o => o && typeof o.label === 'string' && ['boolean', 'number', 'string'].includes(typeof o.value),
  )
  if (declared?.length) return declared
  const allowed = meta.validators?.find(v => v?.fieldKey === field.fieldKey && v.ruleType === 'ENUM_IN')?.params?.allowed
  if (Array.isArray(allowed)) {
    return allowed
      .filter((v): v is Scalar => ['boolean', 'string', 'number'].includes(typeof v))
      .map(value => ({ value, label: String(value) }))
  }
  return field.fieldKey === 'hasSocialSecurity' ? [{ value: true, label: '是' }, { value: false, label: '否' }] : []
}

function coerceFieldValue(field: UiField, raw: string, meta: FormMeta): Scalar {
  const options = optionsFor(field, meta)
  if (options.length) {
    const option = options.find(o => JSON.stringify(o.value) === raw)
    if (!option) throw new Error('请重新选择「' + (field.label || field.fieldKey) + '」。')
    return option.value
  }
  if (field.fieldKey === 'coverageAmount') return raw
  if (field.componentType === 'NUMBER' || field.fieldKey === 'insuredAge') {
    const number = Number(raw)
    if (!Number.isFinite(number)) throw new Error('「' + (field.label || field.fieldKey) + '」必须为有效数值。')
    return number
  }
  if (field.fieldKey === 'hasSocialSecurity') {
    if (raw === 'true' || raw === 'false') return raw === 'true'
    throw new Error('社保字段需输入 true 或 false。')
  }
  return raw
}

export function buildQuotePayload(meta: FormMeta, values: FormValues) {
  const root: Record<string, Scalar> = {}
  const extra: [string, Scalar][] = []
  for (const field of meta.uiFields) {
    const raw = Object.hasOwn(values, field.fieldKey) ? values[field.fieldKey] : ''
    if (!raw?.trim()) continue
    const value = coerceFieldValue(field, raw, meta)
    if (PRIMARY_FIELDS.has(field.fieldKey)) root[field.fieldKey] = value
    else extra.push([field.fieldKey, value])
  }
  return { ...root, productCode: meta.productCode, terminal: meta.terminal, extFields: Object.fromEntries(extra) }
}
