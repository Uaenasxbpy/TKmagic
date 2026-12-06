import { useState, type FormEvent } from 'react'
import { explain, insureApi } from '../../api'
import { Dialog } from '../../components/Dialog'
import type { InsureOrder } from '../../types/domain'

const currency = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' })

export function ApplyOrderDialog({
  quote,
  premium,
  close,
  onOrder,
}: {
  quote: Record<string, unknown>
  premium: number
  close: () => void
  onOrder: (order: InsureOrder) => void
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const fields = new FormData(event.currentTarget)
    setBusy(true)
    setError('')
    try {
      const response = await insureApi.createOrder({
        ...quote,
        userId: String(fields.get('userId')).trim(),
        insuredName: String(fields.get('insuredName')).trim(),
        idCard: String(fields.get('idCard')).trim(),
      })
      onOrder(response.data)
    } catch (e) {
      setError(explain(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <Dialog title="确认模拟投保" busy={busy} close={close}>
      <form onSubmit={submit} autoComplete="off">
        <div className="dialog-body order-fields">
          <p className="dialog-hint">本次试算 {currency.format(premium)}。提交后由服务端重新核价并核保，请填写测试资料。</p>
          <label className="form-label">
            用户编号
            <input name="userId" required maxLength={64} />
          </label>
          <label className="form-label">
            被保险人姓名
            <input name="insuredName" required maxLength={64} />
          </label>
          <label className="form-label">
            投保身份证号
            <input
              name="idCard"
              required
              maxLength={18}
              defaultValue={typeof quote.idCard === 'string' ? quote.idCard : ''}
            />
          </label>
          {error && (
            <div className="notice error" role="alert">
              {error}
            </div>
          )}
        </div>
        <footer className="dialog-footer">
          <button type="button" className="button" disabled={busy} onClick={close}>
            取消
          </button>
          <button className="button primary" disabled={busy}>
            {busy ? '提交中…' : '提交核保'}
          </button>
        </footer>
      </form>
    </Dialog>
  )
}
