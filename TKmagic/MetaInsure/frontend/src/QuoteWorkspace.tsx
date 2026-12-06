import { useEffect, useRef, useState, type FormEvent } from 'react'
import { ArrowRight, Calculator, CircleAlert, ClipboardList, FileCheck2, Layers3, ReceiptText, Smartphone, SquareActivity, Workflow } from 'lucide-react'
import { api, ApiError, explain, type FormMeta, type InsureOrder, type QuoteResult, type Scalar, type UiField } from './data'
import { ApplyDialog } from './Orders'
import './quote.css'

type Values = Record<string, string>
const money = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' })
const primaryFields = new Set(['insuredAge', 'insuredGender', 'coverageAmount', 'hasSocialSecurity', 'idCard'])

function optionsFor(field: UiField, meta: FormMeta) {
  if (field.componentType !== 'SELECT') return []
  const declared = field.options?.filter(o => o && typeof o.label === 'string' && ['boolean', 'number', 'string'].includes(typeof o.value))
  if (declared?.length) return declared
  // 兼容旧版 SELECT 配置：优先从 ENUM_IN 还原选项，无候选值时仍可手动输入。
  const allowed = meta.validators?.find(v => v?.fieldKey === field.fieldKey && v.ruleType === 'ENUM_IN')?.params?.allowed
  if (Array.isArray(allowed)) {
    return allowed.filter((v): v is Scalar => ['boolean', 'string', 'number'].includes(typeof v)).map(value => ({ value, label: String(value) }))
  }
  return field.fieldKey === 'hasSocialSecurity' ? [{ value: true, label: '是' }, { value: false, label: '否' }] : []
}

function formValue(field: UiField, raw: string, meta: FormMeta): Scalar {
  const options = optionsFor(field, meta)
  if (options.length) {
    // option 的 DOM 值始终是字符串。恢复配置给出的原类型，才能区分布尔 false 和文本 "false"。
    const option = options.find(o => JSON.stringify(o.value) === raw)
    if (!option) throw new Error('请重新选择「' + (field.label || field.fieldKey) + '」。')
    return option.value
  }
  // BigDecimal 入参保留十进制原文，避免浏览器先转换为浮点数损失精度。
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

function payload(meta: FormMeta, values: Values) {
  const root: Record<string, Scalar> = {}
  const extra: [string, Scalar][] = []
  for (const field of meta.uiFields) {
    const raw = Object.hasOwn(values, field.fieldKey) ? values[field.fieldKey] : ''
    if (!raw?.trim()) continue
    const value = formValue(field, raw, meta)
    if (primaryFields.has(field.fieldKey)) root[field.fieldKey] = value
    else extra.push([field.fieldKey, value])
  }
  return { ...root, productCode: meta.productCode, terminal: meta.terminal, extFields: Object.fromEntries(extra) }
}

function Tokens({ items, empty }: { items: string[]; empty: string }) {
  return items?.length ? <div className="quote-tags">{items.map((item, i) => <code key={i}>{item}</code>)}</div> : <span className="quote-muted">{empty}</span>
}

function ResultCard({ result, onApply }: { result?: QuoteResult; onApply: () => void }) {
  const section = useRef<HTMLElement>(null)
  useEffect(() => {
    // 窄屏结果排在表单下方，完成后将金额滚入视野。
    if (result && window.matchMedia('(max-width:800px)').matches) section.current?.scrollIntoView({ block: 'start' })
  }, [result])
  return <section ref={section} className="card result-card" aria-label="试算结果">
    <div className="card-title"><span className="title-icon"><ReceiptText size={17} /></span><h3>试算结果</h3></div>
    {result ? <>
      <div className="quote-total" role="status"><span>最终保费</span><strong>{money.format(result.finalPremium)}</strong>
        <small>配置 v{result.configVersion} · {result.configSource}</small></div>
      <div className="quote-lines">
        <div><span>基础费率</span><b>{result.baseRate}</b></div>
        <div><span>原始保费</span><b>{money.format(result.rawPremium)}</b></div>
        {result.discounts?.map((discount, index) => <div className="discount-line" key={index}>
          <span>优惠金额<small>{discount.hook} · × {discount.multiplier}</small></span><b>−{money.format(discount.amount)}</b></div>)}
        {result.rateDegraded && <p className="quote-warning">本次按配置的默认费率降级试算。</p>}
      </div>
      <div className="quote-audit"><h4><FileCheck2 size={14} />已执行校验</h4><Tokens items={result.executedValidators} empty="无通用校验" />
        <h4><Workflow size={14} />已执行扩展</h4><Tokens items={result.appliedHooks} empty="无扩展执行" /></div>
      <div className="quote-trace"><SquareActivity size={13} /><span>试算 Trace ID</span><code>{result.traceId}</code></div>
      <div className="quote-action"><button className="button primary" onClick={onApply}>按本次试算投保<ArrowRight size={15} /></button></div>
    </> : <div className="quote-empty"><span><Calculator size={25} /></span><strong>等待试算</strong><p>提交投保信息后，可查看保费明细与执行记录。</p></div>}
  </section>
}

type QuoteProps = { code: string; name: string; refresh: number; onOrder: (order: InsureOrder) => void }
export function QuoteWorkspace(props: QuoteProps) {
  const [terminal, setTerminal] = useState('APP')
  return <QuoteForm key={terminal} {...props} terminal={terminal} setTerminal={setTerminal} />
}

function QuoteForm({ code, name, terminal, setTerminal, refresh, onOrder }: QuoteProps & {
  terminal: string; setTerminal: (next: string) => void
}) {
  const [meta, setMeta] = useState<FormMeta>()
  const [values, setValues] = useState<Values>({})
  const [result, setResult] = useState<QuoteResult>()
  const [error, setError] = useState('')
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [applying, setApplying] = useState(false)
  const scope = useRef<AbortController | null>(null)
  const previous = useRef<FormMeta | undefined>(undefined)

  function acceptForm(next: FormMeta) {
    const oldMeta = previous.current
    previous.current = next
    setMeta(next)
    // 热更新尽量保留已填信息；移除已下线字段、控件类型已变或选项失效的值。
    if (oldMeta) setValues(old => Object.fromEntries(Object.entries(old).filter(([key, value]) => {
      const field = next.uiFields.find(f => f.fieldKey === key)
      if (!field || field.componentType !== oldMeta.uiFields.find(f => f.fieldKey === key)?.componentType) return false
      const options = optionsFor(field, next)
      return !options.length || options.some(o => JSON.stringify(o.value) === value)
    })))
  }

  useEffect(() => {
    // 切换产品、终端或手动刷新后，取消旧会话中的表单与试算请求，避免旧报价覆盖新输入。
    const abort = new AbortController()
    scope.current = abort
    setMeta(undefined); setResult(undefined); setNote(''); setError(''); setBusy(false)
    api.form(code, terminal, abort.signal).then(({ data }) => {
      if (!abort.signal.aborted) acceptForm(data)
    }).catch(e => {
      if (!abort.signal.aborted) setError(e instanceof ApiError && e.status === 404 ? '此产品尚无生效配置，请先发布配置后试算。' : explain(e))
    })
    return () => abort.abort()
  }, [code, terminal, refresh])

  function edit(field: string, value: string) {
    setValues(old => ({ ...old, [field]: value }))
    setResult(undefined); setError('')
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    const signal = scope.current?.signal
    if (!meta || !signal || busy) return
    setBusy(true); setResult(undefined); setError(''); setNote('')
    try {
      // 其他节点可能刚发布或回滚。先核对表单版本，变化后交由操作人确认新的字段约束。
      const latest = (await api.form(code, terminal, signal)).data
      if (signal.aborted) return
      if (latest.configVersion !== meta.configVersion) {
        acceptForm(latest)
        setNote('配置已更新至 v' + latest.configVersion + '，请核对表单后重新试算。')
        return
      }
      const response = await api.quote(payload(latest, values), signal)
      if (signal.aborted) return
      setResult({ ...response.data, traceId: response.data.traceId || response.traceId || '—' })
      // 表单与试算是两个独立请求，最终显示试算响应中实际执行的版本。
      if (response.data.configVersion !== latest.configVersion) {
        setNote('试算期间配置已更新，本次结果采用 v' + response.data.configVersion + '。请刷新查看最新表单。')
      }
    } catch (e) {
      if (!signal.aborted) setError(explain(e))
    } finally {
      if (!signal.aborted) setBusy(false)
    }
  }

  return <>
    <header className="quote-product"><span className="quote-product-icon"><Layers3 size={24} /></span>
      <div><h2>{meta?.productName || name}</h2><code>{code}</code></div>
      <label className="terminal-switch"><Smartphone size={15} /><span>试算终端</span>
        <select value={terminal} onChange={e => setTerminal(e.target.value)}>
          <option value="APP">APP</option><option value="H5">H5</option><option value="MINI_APP">小程序</option><option value="WECHAT_OFFICIAL">微信公众号</option>
        </select></label>
    </header>
    <div className="quote-grid"><section className="card quote-input" aria-label="投保信息">
    <div className="card-title"><span className="title-icon"><ClipboardList size={17} /></span><h3>投保信息</h3>
      {meta && <span className="card-count">表单 v{meta.configVersion} · {meta.configSource}</span>}</div>
    {note && <p className="quote-note" role="status">{note}</p>}
    {!meta && !error && <p className="quote-note" role="status">正在加载生效表单…</p>}
    {error && <div className="notice error" role="alert"><CircleAlert size={16} /><span>{error}</span></div>}
    {meta && <form autoComplete="off" onSubmit={submit}>
      {meta.authorizationHint && <p className="quote-note">{meta.authorizationHint}</p>}
      <div className="quote-fields">{meta.uiFields.map(field => {
        const choices = optionsFor(field, meta)
        const required = Boolean(field.required)
        const value = Object.hasOwn(values, field.fieldKey) ? values[field.fieldKey] : ''
        const label = field.displayLabel || field.label || field.fieldKey
        return <label className="form-label" key={field.fieldKey} data-component={field.componentId}><span>{label}{required && <i aria-hidden="true"> *</i>}</span>
          {choices.length ? <select disabled={busy} required={required} value={value} onChange={e => edit(field.fieldKey, e.target.value)}>
            <option value="">请选择</option>{choices.map((o, i) => <option key={i} value={JSON.stringify(o.value)}>{o.label}</option>)}
          </select> : <input type={field.componentType === 'NUMBER' ? 'number' : field.componentType === 'DATE' ? 'date' : 'text'}
            step={field.componentType === 'NUMBER' ? (field.fieldKey === 'insuredAge' ? '1' : 'any') : undefined}
            spellCheck={false} disabled={busy} required={required} value={value}
            onChange={e => edit(field.fieldKey, e.target.value)} />}
        </label>
      })}</div>
      <details className="form-rules"><summary>表单规则与扩展</summary>
        {(meta.amountUnit || meta.dateFormat) && <p>金额单位 {meta.amountUnit} · 日期格式 {meta.dateFormat}</p>}
        <h4>配置校验</h4><Tokens items={(meta.validators || []).filter(Boolean).map(v => v.fieldKey + ':' + v.ruleType)} empty="未声明校验规则" />
        <h4>配置扩展</h4><Tokens items={meta.customExtHooks} empty="未声明扩展点" />
        <h4>表单已执行扩展</h4><Tokens items={meta.appliedHooks} empty="无表单扩展执行" />
      </details>
      <div className="quote-action"><button className="button primary" disabled={busy}>{busy ? '正在试算…' : '计算保费'}<ArrowRight size={16} /></button></div>
    </form>}
  </section><ResultCard result={result} onApply={() => setApplying(true)} /></div>
  {applying && result && meta && <ApplyDialog quote={payload(meta, values)} premium={result.finalPremium}
    close={() => setApplying(false)} onOrder={onOrder} />}</>
}
