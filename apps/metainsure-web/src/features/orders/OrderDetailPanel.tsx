import { useEffect, useState, type FormEvent } from 'react'
import { Banknote, CreditCard, FileCheck2, RefreshCw } from 'lucide-react'
import { ApiError, explain, insureApi, paymentApi } from '../../api'
import type { Channel, InsureOrder, PaymentOrder } from '../../types/domain'

const currency = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' })
const orderNames: Record<string, string> = {
  INIT: '已建单',
  UNDERWRITING: '核保中',
  WAIT_PAY: '待支付',
  PAID: '已支付，待签发',
  ISSUED: '已承保',
  UNDERWRITE_REJECTED: '核保拒绝',
  CLOSED: '已关闭',
}
const payNames: Record<string, string> = {
  INIT: '待受理',
  PAYING: '支付处理中',
  SUCCESS: '支付成功',
  FAILED: '支付失败',
  CLOSED: '支付关闭',
}
const channelNames: Record<Channel, string> = { BANK_BIND_PAY: '银行绑卡支付', JD_PAY: '京东支付' }

export function OrderDetailPanel({ no, refresh }: { no: string; refresh: number }) {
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
        const o = await insureApi.order(no, abort.signal)
        if (abort.signal.aborted) return
        setOrder(o.data)
        const p = await paymentApi.payment(no, abort.signal).catch(e => {
          if (e instanceof ApiError && e.status === 404) return undefined
          throw e
        })
        if (abort.signal.aborted) return
        setPayment(p?.data)
        setPaymentChecked(true)
        setQueryError('')
        if (
          ['INIT', 'UNDERWRITING', 'PAID'].includes(o.data.orderStatus) ||
          (o.data.orderStatus === 'WAIT_PAY' && ['INIT', 'PAYING', 'SUCCESS'].includes(p?.data.payStatus || ''))
        ) {
          timer = setTimeout(check, 1500)
        }
      } catch (e) {
        if (!abort.signal.aborted) setQueryError(explain(e))
      }
    }
    void check()
    return () => {
      abort.abort()
      clearTimeout(timer)
    }
  }, [no, refresh, revision])

  async function bind(event: FormEvent) {
    event.preventDefault()
    if (busy || !order?.userId) return
    setBusy(true)
    setActionError('')
    try {
      const response = await paymentApi.bind(order.userId, bankCode.trim(), cardNo.trim())
      setAgreement(response.data.agreementNo)
      setCardNo('')
    } catch (e) {
      setActionError(explain(e))
    } finally {
      setBusy(false)
    }
  }

  async function pay() {
    if (busy || !order || order.orderStatus !== 'WAIT_PAY') return
    setBusy(true)
    setActionError('')
    try {
      setPayment((await paymentApi.pay(no, channel, channel === 'BANK_BIND_PAY' ? agreement.trim() : undefined)).data)
      setRevision(n => n + 1)
    } catch (e) {
      setActionError(explain(e))
      setRevision(n => n + 1)
    } finally {
      setBusy(false)
    }
  }

  const canPay = order?.orderStatus === 'WAIT_PAY' && paymentChecked && !queryError && !payment
  return (
    <>
      {queryError && (
        <p className="notice error" role="alert">
          {queryError}
        </p>
      )}
      {!order ? (
        !queryError && <p className="quote-note">正在查询订单…</p>
      ) : (
        <div className="quote-grid">
          <section className="card">
            <div className="card-title">
              <span className="title-icon">
                <FileCheck2 size={17} />
              </span>
              <h3>投保与承保进度</h3>
              <button className="text-button order-refresh" onClick={() => setRevision(n => n + 1)}>
                <RefreshCw size={14} />
                刷新进度
              </button>
            </div>
            <div className="order-summary">
              <strong>{orderNames[order.orderStatus] || order.orderStatus}</strong>
              <code>{order.orderNo}</code>
            </div>
            <dl className="order-data">
              <dt>产品编码</dt>
              <dd>{order.productCode}</dd>
              <dt>投保终端</dt>
              <dd>{order.terminal}</dd>
              <dt>核定保费</dt>
              <dd>{currency.format(order.premium)}</dd>
              <dt>核保编号</dt>
              <dd>{order.underwriteNo || '—'}</dd>
              <dt>保单号</dt>
              <dd>{order.policyNo || (['UNDERWRITE_REJECTED', 'CLOSED'].includes(order.orderStatus) ? '—' : '待签发')}</dd>
            </dl>
          </section>
          <section className="card">
            <div className="card-title">
              <span className="title-icon">
                <Banknote size={17} />
              </span>
              <h3>模拟支付</h3>
            </div>
            {canPay && (
              <div className="order-fields">
                <label className="form-label">
                  支付渠道
                  <select
                    value={channel}
                    disabled={busy}
                    onChange={e => {
                      setChannel(e.target.value as Channel)
                      setActionError('')
                    }}
                  >
                    <option value="JD_PAY">京东支付</option>
                    <option value="BANK_BIND_PAY">银行绑卡支付</option>
                  </select>
                </label>
                {channel === 'BANK_BIND_PAY' && (
                  <>
                    <form className="bind-fields" onSubmit={bind} autoComplete="off">
                      <label className="form-label">
                        银行代码
                        <input
                          value={bankCode}
                          required
                          maxLength={32}
                          placeholder="例如 ICBC"
                          onChange={e => setBankCode(e.target.value)}
                        />
                      </label>
                      <label className="form-label">
                        测试银行卡号
                        <input
                          type="password"
                          inputMode="numeric"
                          required
                          maxLength={32}
                          placeholder="仅填写模拟卡号"
                          value={cardNo}
                          onChange={e => setCardNo(e.target.value)}
                        />
                      </label>
                      <button className="button" disabled={busy}>
                        <CreditCard size={15} />
                        模拟绑卡
                      </button>
                    </form>
                    <label className="form-label">
                      签约协议号
                      <input
                        value={agreement}
                        placeholder="可填写已绑定的模拟协议号"
                        onChange={e => setAgreement(e.target.value)}
                      />
                    </label>
                  </>
                )}
                <button
                  className="button primary"
                  disabled={busy || (channel === 'BANK_BIND_PAY' && !agreement.trim())}
                  onClick={pay}
                >
                  {busy ? '处理中…' : '确认模拟支付 ' + currency.format(order.premium)}
                </button>
              </div>
            )}
            {actionError && (
              <div className="notice error" role="alert">
                {actionError}
              </div>
            )}
            {payment ? (
              <>
                <dl className="order-data">
                  <dt>支付状态</dt>
                  <dd>{payNames[payment.payStatus] || payment.payStatus}</dd>
                  <dt>支付渠道</dt>
                  <dd>{channelNames[payment.channelCode as Channel] || payment.channelCode}</dd>
                  <dt>支付金额</dt>
                  <dd>{currency.format(payment.amount)}</dd>
                  <dt>支付单号</dt>
                  <dd>{payment.payNo}</dd>
                </dl>
                <div className="order-audit">
                  <h4>回调审计</h4>
                  {payment.callbacks?.length ? (
                    payment.callbacks.map((c, i) => (
                      <div key={i}>
                        <span>
                          {c.verifyStatus} · {c.handleStatus}
                        </span>
                        <code>{c.traceId}</code>
                      </div>
                    ))
                  ) : (
                    <p>暂无回调记录</p>
                  )}
                </div>
              </>
            ) : (
              !canPay && <p className="quote-note">当前订单暂无支付流水。</p>
            )}
          </section>
        </div>
      )}
    </>
  )
}
