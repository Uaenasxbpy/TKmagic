import { useEffect, useRef, useState, type FormEvent } from 'react'
import { ArrowRight, CircleAlert, ClipboardList, Layers3, Smartphone } from 'lucide-react'
import { ApiError, explain, insureApi } from '../../api'
import type { FormMeta, InsureOrder, QuoteResult } from '../../types/domain'
import { ApplyOrderDialog } from '../orders/ApplyOrderDialog'
import { buildQuotePayload, optionsFor, type FormValues } from './quoteFormUtils'
import { QuoteResultCard, TokenList } from './QuoteResultCard'
import '../../styles/quote.css'

type QuoteProps = { code: string; name: string; refresh: number; onOrder: (order: InsureOrder) => void }

export function QuoteWorkspace(props: QuoteProps) {
  const [terminal, setTerminal] = useState('APP')
  return <QuoteForm key={terminal} {...props} terminal={terminal} setTerminal={setTerminal} />
}

function QuoteForm({
  code,
  name,
  terminal,
  setTerminal,
  refresh,
  onOrder,
}: QuoteProps & { terminal: string; setTerminal: (next: string) => void }) {
  const [meta, setMeta] = useState<FormMeta>()
  const [values, setValues] = useState<FormValues>({})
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
    if (oldMeta) {
      setValues(old =>
        Object.fromEntries(
          Object.entries(old).filter(([key, value]) => {
            const field = next.uiFields.find(f => f.fieldKey === key)
            if (!field || field.componentType !== oldMeta.uiFields.find(f => f.fieldKey === key)?.componentType) {
              return false
            }
            const options = optionsFor(field, next)
            return !options.length || options.some(o => JSON.stringify(o.value) === value)
          }),
        ),
      )
    }
  }

  useEffect(() => {
    const abort = new AbortController()
    scope.current = abort
    setMeta(undefined)
    setResult(undefined)
    setNote('')
    setError('')
    setBusy(false)
    insureApi
      .form(code, terminal, abort.signal)
      .then(({ data }) => {
        if (!abort.signal.aborted) acceptForm(data)
      })
      .catch(e => {
        if (!abort.signal.aborted) {
          setError(e instanceof ApiError && e.status === 404 ? '此产品尚无生效配置，请先发布配置后试算。' : explain(e))
        }
      })
    return () => abort.abort()
  }, [code, terminal, refresh])

  function edit(field: string, value: string) {
    setValues(old => ({ ...old, [field]: value }))
    setResult(undefined)
    setError('')
  }

  async function submit(event: FormEvent) {
    event.preventDefault()
    const signal = scope.current?.signal
    if (!meta || !signal || busy) return
    setBusy(true)
    setResult(undefined)
    setError('')
    setNote('')
    try {
      const latest = (await insureApi.form(code, terminal, signal)).data
      if (signal.aborted) return
      if (latest.configVersion !== meta.configVersion) {
        acceptForm(latest)
        setNote('配置已更新至 v' + latest.configVersion + '，请核对表单后重新试算。')
        return
      }
      const response = await insureApi.quote(buildQuotePayload(latest, values), signal)
      if (signal.aborted) return
      setResult({ ...response.data, traceId: response.data.traceId || response.traceId || '—' })
      if (response.data.configVersion !== latest.configVersion) {
        setNote('试算期间配置已更新，本次结果采用 v' + response.data.configVersion + '。请刷新查看最新表单。')
      }
    } catch (e) {
      if (!signal.aborted) setError(explain(e))
    } finally {
      if (!signal.aborted) setBusy(false)
    }
  }

  return (
    <>
      <header className="quote-product">
        <span className="quote-product-icon">
          <Layers3 size={24} />
        </span>
        <div>
          <h2>{meta?.productName || name}</h2>
          <code>{code}</code>
        </div>
        <label className="terminal-switch">
          <Smartphone size={15} />
          <span>试算终端</span>
          <select value={terminal} onChange={e => setTerminal(e.target.value)}>
            <option value="APP">APP</option>
            <option value="H5">H5</option>
            <option value="MINI_APP">小程序</option>
            <option value="WECHAT_OFFICIAL">微信公众号</option>
          </select>
        </label>
      </header>
      <div className="quote-grid">
        <section className="card quote-input" aria-label="投保信息">
          <div className="card-title">
            <span className="title-icon">
              <ClipboardList size={17} />
            </span>
            <h3>投保信息</h3>
            {meta && (
              <span className="card-count">
                表单 v{meta.configVersion} · {meta.configSource}
              </span>
            )}
          </div>
          {note && (
            <p className="quote-note" role="status">
              {note}
            </p>
          )}
          {!meta && !error && (
            <p className="quote-note" role="status">
              正在加载生效表单…
            </p>
          )}
          {error && (
            <div className="notice error" role="alert">
              <CircleAlert size={16} />
              <span>{error}</span>
            </div>
          )}
          {meta && (
            <form autoComplete="off" onSubmit={submit}>
              {meta.authorizationHint && <p className="quote-note">{meta.authorizationHint}</p>}
              <div className="quote-fields">
                {meta.uiFields.map(field => {
                  const choices = optionsFor(field, meta)
                  const required = Boolean(field.required)
                  const value = Object.hasOwn(values, field.fieldKey) ? values[field.fieldKey] : ''
                  const label = field.displayLabel || field.label || field.fieldKey
                  return (
                    <label className="form-label" key={field.fieldKey} data-component={field.componentId}>
                      <span>
                        {label}
                        {required && <i aria-hidden="true"> *</i>}
                      </span>
                      {choices.length ? (
                        <select
                          disabled={busy}
                          required={required}
                          value={value}
                          onChange={e => edit(field.fieldKey, e.target.value)}
                        >
                          <option value="">请选择</option>
                          {choices.map((o, i) => (
                            <option key={i} value={JSON.stringify(o.value)}>
                              {o.label}
                            </option>
                          ))}
                        </select>
                      ) : (
                        <input
                          type={field.componentType === 'NUMBER' ? 'number' : field.componentType === 'DATE' ? 'date' : 'text'}
                          step={field.componentType === 'NUMBER' ? (field.fieldKey === 'insuredAge' ? '1' : 'any') : undefined}
                          spellCheck={false}
                          disabled={busy}
                          required={required}
                          value={value}
                          onChange={e => edit(field.fieldKey, e.target.value)}
                        />
                      )}
                    </label>
                  )
                })}
              </div>
              <details className="form-rules">
                <summary>表单规则与扩展</summary>
                {(meta.amountUnit || meta.dateFormat) && (
                  <p>
                    金额单位 {meta.amountUnit} · 日期格式 {meta.dateFormat}
                  </p>
                )}
                <h4>配置校验</h4>
                <TokenList items={(meta.validators || []).filter(Boolean).map(v => v.fieldKey + ':' + v.ruleType)} empty="未声明校验规则" />
                <h4>配置扩展</h4>
                <TokenList items={meta.customExtHooks} empty="未声明扩展点" />
                <h4>表单已执行扩展</h4>
                <TokenList items={meta.appliedHooks} empty="无表单扩展执行" />
              </details>
              <div className="quote-action">
                <button className="button primary" disabled={busy}>
                  {busy ? '正在试算…' : '计算保费'}
                  <ArrowRight size={16} />
                </button>
              </div>
            </form>
          )}
        </section>
        <QuoteResultCard result={result} onApply={() => setApplying(true)} />
      </div>
      {applying && result && meta && (
        <ApplyOrderDialog
          quote={buildQuotePayload(meta, values)}
          premium={result.finalPremium}
          close={() => setApplying(false)}
          onOrder={onOrder}
        />
      )}
    </>
  )
}
