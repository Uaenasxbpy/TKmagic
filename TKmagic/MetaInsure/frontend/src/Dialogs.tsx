import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { Braces, Search, Upload, X } from 'lucide-react'
import { api, explain, samples, type Config, type Version } from './data'

export function Dialog({ title, busy = false, close, children, wide = false }: {
  title: string; busy?: boolean; close: () => void; children: ReactNode; wide?: boolean
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])
  return <dialog ref={ref} className={wide ? 'dialog wide' : 'dialog'} aria-labelledby="dialog-heading"
    onCancel={e => { e.preventDefault(); if (!busy) close() }}>
    <header className="dialog-header"><h2 id="dialog-heading">{title}</h2>
      <button type="button" className="icon-button" disabled={busy} onClick={close} aria-label="关闭"><X size={18} /></button>
    </header>
    {children}
  </dialog>
}

const pretty = (value: unknown) => JSON.stringify(value, null, 2)

export function PublishDialog({ config, productCode, close, done }: {
  config?: Config; productCode: string; close: () => void; done: (version: Version) => void
}) {
  // 编辑独立的 JSON 草稿，提交前检查语法；版本分配与业务校验交给服务端。
  const [draft, setDraft] = useState(() => pretty(config || { ...samples[0], productCode, productName: '' }))
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  function parse() {
    try { return JSON.parse(draft) } catch { throw new Error('JSON 语法错误，请检查引号、逗号与括号。') }
  }
  function format() {
    try { setDraft(pretty(parse())); setError('') } catch (e) { setError(explain(e)) }
  }
  async function publish(event: FormEvent) {
    event.preventDefault()
    setError('')
    setBusy(true)
    try {
      const parsed = parse()
      if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) throw new Error('配置必须是一个 JSON 对象。')
      done((await api.publish(draft)).data)
    } catch (e) { setError(explain(e)) } finally { setBusy(false) }
  }
  return <Dialog title="发布产品配置" wide close={close} busy={busy}>
    <form onSubmit={publish}>
      <div className="dialog-body">
        <p className="dialog-hint">配置通过校验后立即生效，版本号由服务端分配。</p>
        <label className="form-label">载入样本
          <select disabled={busy} defaultValue="" onChange={e => {
            const sample = samples.find(s => s.productCode === e.target.value)
            if (sample) { setDraft(pretty(sample)); setError('') }
            e.target.value = ''
          }}><option value="">选择样本以替换编辑内容</option>{samples.map(s => <option value={s.productCode} key={s.productCode}>{s.productName}</option>)}</select>
        </label>
        <div className="editor-label"><label htmlFor="config-json">配置 JSON</label>
          <button type="button" className="text-button" disabled={busy} onClick={format}><Braces size={14} />格式化</button>
        </div>
        <textarea id="config-json" className="code-editor" spellCheck={false} disabled={busy}
          value={draft} onChange={e => { setDraft(e.target.value); setError('') }} />
        {error && <div className="notice error" role="alert">{error}</div>}
      </div>
      <footer className="dialog-footer">
        <button type="button" className="button" onClick={close} disabled={busy}>取消</button>
        <button className="button primary" disabled={busy}><Upload size={16} />{busy ? '发布中…' : '确认发布'}</button>
      </footer>
    </form>
  </Dialog>
}

export function OpenDialog({ close, submit }: { close: () => void; submit: (code: string) => void }) {
  const [code, setCode] = useState('')
  return <Dialog title="按编码打开产品" close={close}><form onSubmit={e => { e.preventDefault(); if (code.trim()) submit(code.trim()) }}>
    <div className="dialog-body">
      <label className="form-label">产品编码<input required autoFocus maxLength={64} value={code} placeholder="例如 PROD_MED_STD_001"
        onChange={e => setCode(e.target.value)} /></label>
    </div>
    <footer className="dialog-footer"><button type="button" className="button" onClick={close}>取消</button>
      <button className="button primary" disabled={!code.trim()}><Search size={16} />查询产品</button></footer>
  </form></Dialog>
}

export function RollbackDialog({ target, close, done }: { target: Version; close: () => void; done: (version: Version) => void }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function rollback() {
    // 目标版本取自打开确认框时的历史记录，等待服务端确认后再刷新生效配置。
    setBusy(true); setError('')
    try { done((await api.rollback(target.productCode, target.version)).data) }
    catch (e) { setError(explain(e)) } finally { setBusy(false) }
  }
  return <Dialog title={'回滚至 v' + target.version} close={close} busy={busy}>
    <div className="dialog-body"><p className="rollback-text">确认将「{target.productName}」的 v{target.version} 重新设为生效版本？当前版本将归档。</p>
      {error && <div className="notice error" role="alert">{error}</div>}
    </div>
    <footer className="dialog-footer"><button className="button" onClick={close} disabled={busy}>取消</button>
      <button className="button primary" onClick={rollback} disabled={busy}>{busy ? '回滚中…' : '确认回滚'}</button></footer>
  </Dialog>
}
