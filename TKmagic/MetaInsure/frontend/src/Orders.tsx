import { useEffect, useState, type FormEvent } from 'react'
import { Banknote, ClipboardCheck, CreditCard, FileCheck2, RefreshCw, Search } from 'lucide-react'
import { api, ApiError, explain, type Channel, type InsureOrder, type PaymentOrder } from './data'
import { Dialog } from './Dialogs'
import './orders.css'

const currency = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' })
const orderNames: Record<string, string> = { INIT: '已建单', UNDERWRITING: '核保中', WAIT_PAY: '待支付', PAID: '已支付，待签发', ISSUED: '已承保', UNDERWRITE_REJECTED: '核保拒绝', CLOSED: '已关闭' }
const payNames: Record<string, string> = { INIT: '待受理', PAYING: '支付处理中', SUCCESS: '支付成功', FAILED: '支付失败', CLOSED: '支付关闭' }
const channelNames: Record<Channel, string> = { BANK_BIND_PAY: '银行绑卡支付', JD_PAY: '京东支付' }
const storageKey = 'metainsure:last-order'

// 当前标签页只记住最近的订单号，姓名、身份证、卡号与协议号都不进入浏览器存储。
export function lastOrderNo() { try { return sessionStorage.getItem(storageKey) || '' } catch { return '' } }
export function rememberOrder(no: string) { try { sessionStorage.setItem(storageKey, no) } catch { /* 关闭存储时仍可手动查单。 */ } }

export function ApplyDialog({ quote, premium, close, onOrder }: {
  quote: Record<string, unknown>; premium: number; close: () => void; onOrder: (order: InsureOrder) => void
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const fields = new FormData(event.currentTarget)
    setBusy(true); setError('')
    try {
      const response = await api.createOrder({ ...quote, userId: String(fields.get('userId')).trim(),
        insuredName: String(fields.get('insuredName')).trim(), idCard: String(fields.get('idCard')).trim() })
      onOrder(response.data)
    } catch (e) { setError(explain(e)) } finally { setBusy(false) }
  }
  return <Dialog title="确认模拟投保" busy={busy} close={close}><form onSubmit={submit} autoComplete="off">
    <div className="dialog-body order-fields"><p className="dialog-hint">本次试算 {currency.format(premium)}。提交后由服务端重新核价并核保，请填写测试资料。</p>
      <label className="form-label">用户编号<input name="userId" required maxLength={64} /></label>
      <label className="form-label">被保险人姓名<input name="insuredName" required maxLength={64} /></label>
      <label className="form-label">投保身份证号<input name="idCard" required maxLength={18} defaultValue={typeof quote.idCard === 'string' ? quote.idCard : ''} /></label>
      {error && <div className="notice error" role="alert">{error}</div>}</div>
    <footer className="dialog-footer"><button type="button" className="button" disabled={busy} onClick={close}>取消</button>
      <button className="button primary" disabled={busy}>{busy ? '提交中…' : '提交核保'}</button></footer>
  </form></Dialog>
}

export function OrderWorkspace({ orderNo, choose, quote }: { orderNo: string; choose: (n: string) => void; quote: () => void }) {
  const [lookup, setLookup] = useState(orderNo)
  const [refresh, setRefresh] = useState(0)
  return <>
    <form className="order-search" onSubmit={e => { e.preventDefault(); if (lookup.trim()) { choose(lookup.trim()); setRefresh(n => n + 1) } }}>
      <label className="form-label">投保单号<input value={lookup} maxLength={64} required placeholder="输入订单号"
        onChange={e => setLookup(e.target.value)} /></label><button className="button"><Search size={15} />查询订单</button>
    </form>
    {orderNo ? <OrderDetails key={orderNo} no={orderNo} refresh={refresh} />
      : <div className="card empty"><ClipboardCheck size={24} /><strong>尚未打开订单</strong><span>输入订单号查询，或从产品试算开始模拟投保。</span>
        <button className="button primary" onClick={quote}>前往试算</button></div>}
  </>
}

function OrderDetails({ no, refresh }: { no: string; refresh: number }) {
  const [order, setOrder] = useState<InsureOrder>()
  const [payment, setPayment] = useState<PaymentOrder>()
  const [paymentChecked, setPaymentChecked] = useState(false)
  const [revision, setRevision] = useState(0)
  const [queryError, setQueryError] = useState('')
  const [actionError, setActionError] = useState('')
  const [busy, setBusy] = useState(false)
  const [channel, setChannel] = useState<Channel>('JD_PAY')
  const [agreement, setAgreement] = useState('')
  const [bankCode, setBankCode] = useState('')
  const [cardNo, setCardNo] = useState('')

  useEffect(() => {
    const abort = new AbortController()
    let timer: ReturnType<typeof setTimeout>
    async function check() {
      try {
        const o = await api.order(no, abort.signal)
        if (abort.signal.aborted) return
        setOrder(o.data)
        const p = await api.payment(no, abort.signal).catch(e => {
          if (e instanceof ApiError && e.status === 404) return undefined
          throw e
        })
        if (abort.signal.aborted) return
        setPayment(p?.data); setPaymentChecked(true); setQueryError('')
        // 核保、扣款和支付后签发均可能异步完成；只在处理中轮询，终态停止。
        if (['INIT', 'UNDERWRITING', 'PAID'].includes(o.data.orderStatus) || (o.data.orderStatus === 'WAIT_PAY' && ['INIT', 'PAYING', 'SUCCESS'].includes(p?.data.payStatus || ''))) {
          timer = setTimeout(check, 1500)
        }
      } catch (e) {
        if (!abort.signal.aborted) setQueryError(explain(e))
      }
    }
    void check()
    return () => { abort.abort(); clearTimeout(timer) }
  }, [no, refresh, revision])

  async function bind(event: FormEvent) {
    event.preventDefault()
    if (busy || !order?.userId) return
    setBusy(true); setActionError('')
    try {
      const response = await api.bind(order.userId, bankCode.trim(), cardNo.trim())
      setAgreement(response.data.agreementNo); setCardNo('')
    } catch (e) { setActionError(explain(e)) } finally { setBusy(false) }
  }
  async function pay() {
    if (busy || !order || order.orderStatus !== 'WAIT_PAY') return
    setBusy(true); setActionError('')
    try {
      setPayment((await api.pay(no, channel, channel === 'BANK_BIND_PAY' ? agreement.trim() : undefined)).data)
      setRevision(n => n + 1)
    } catch (e) { setActionError(explain(e)); setRevision(n => n + 1) } finally { setBusy(false) }
  }
  const canPay = order?.orderStatus === 'WAIT_PAY' && paymentChecked && !queryError && !payment
  return <>
    {queryError && <p className="notice error" role="alert">{queryError}</p>}
    {!order ? !queryError && <p className="quote-note">正在查询订单…</p> : <div className="quote-grid">
      <section className="card"><div className="card-title"><span className="title-icon"><FileCheck2 size={17} /></span><h3>投保与承保进度</h3>
        <button className="text-button order-refresh" onClick={() => setRevision(n => n + 1)}><RefreshCw size={14} />刷新进度</button></div>
        <div className="order-summary"><strong>{orderNames[order.orderStatus] || order.orderStatus}</strong><code>{order.orderNo}</code></div>
        <dl className="order-data"><dt>产品编码</dt><dd>{order.productCode}</dd><dt>投保终端</dt><dd>{order.terminal}</dd>
          <dt>核定保费</dt><dd>{currency.format(order.premium)}</dd><dt>核保编号</dt><dd>{order.underwriteNo || '—'}</dd>
          <dt>保单号</dt><dd>{order.policyNo || (['UNDERWRITE_REJECTED', 'CLOSED'].includes(order.orderStatus) ? '—' : '待签发')}</dd></dl>
      </section>
      <section className="card"><div className="card-title"><span className="title-icon"><Banknote size={17} /></span><h3>模拟支付</h3></div>
        {canPay && <div className="order-fields"><label className="form-label">支付渠道<select value={channel} disabled={busy}
          onChange={e => { setChannel(e.target.value as Channel); setActionError('') }}><option value="JD_PAY">京东支付</option><option value="BANK_BIND_PAY">银行绑卡支付</option></select></label>
          {channel === 'BANK_BIND_PAY' && <>
            <form className="bind-fields" onSubmit={bind} autoComplete="off">
              <label className="form-label">银行代码<input value={bankCode} required maxLength={32} placeholder="例如 ICBC" onChange={e => setBankCode(e.target.value)} /></label>
              <label className="form-label">测试银行卡号<input type="password" inputMode="numeric" required maxLength={32} placeholder="仅填写模拟卡号" value={cardNo} onChange={e => setCardNo(e.target.value)} /></label>
              <button className="button" disabled={busy}><CreditCard size={15} />模拟绑卡</button>
            </form>
            <label className="form-label">签约协议号<input value={agreement} placeholder="可填写已绑定的模拟协议号" onChange={e => setAgreement(e.target.value)} /></label>
          </>}
          <button className="button primary" disabled={busy || (channel === 'BANK_BIND_PAY' && !agreement.trim())} onClick={pay}>
            {busy ? '处理中…' : '确认模拟支付 ' + currency.format(order.premium)}</button>
        </div>}
        {actionError && <div className="notice error" role="alert">{actionError}</div>}
        {payment ? <>
          <dl className="order-data"><dt>支付状态</dt><dd>{payNames[payment.payStatus] || payment.payStatus}</dd>
            <dt>支付渠道</dt><dd>{channelNames[payment.channelCode as Channel] || payment.channelCode}</dd>
            <dt>支付金额</dt><dd>{currency.format(payment.amount)}</dd><dt>支付单号</dt><dd>{payment.payNo}</dd></dl>
          <div className="order-audit"><h4>回调审计</h4>{payment.callbacks?.length ? payment.callbacks.map((c, i) =>
            <div key={i}><span>{c.verifyStatus} · {c.handleStatus}</span><code>{c.traceId}</code></div>) : <p>暂无回调记录</p>}</div>
        </> : !canPay && <p className="quote-note">当前订单暂无支付流水。</p>}
      </section>
    </div>}
  </>
}
