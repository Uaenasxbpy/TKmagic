import { useState } from 'react'
import { ClipboardCheck, Search } from 'lucide-react'
import { OrderDetailPanel } from './OrderDetailPanel'
import '../../styles/orders.css'

export function OrderWorkspace({
  orderNo,
  choose,
  quote,
}: {
  orderNo: string
  choose: (n: string) => void
  quote: () => void
}) {
  const [lookup, setLookup] = useState(orderNo)
  const [refresh, setRefresh] = useState(0)

  return (
    <>
      <form
        className="order-search"
        onSubmit={e => {
          e.preventDefault()
          if (lookup.trim()) {
            choose(lookup.trim())
            setRefresh(n => n + 1)
          }
        }}
      >
        <label className="form-label">
          投保单号
          <input
            value={lookup}
            maxLength={64}
            required
            placeholder="输入订单号"
            onChange={e => setLookup(e.target.value)}
          />
        </label>
        <button className="button">
          <Search size={15} />
          查询订单
        </button>
      </form>
      {orderNo ? (
        <OrderDetailPanel key={orderNo} no={orderNo} refresh={refresh} />
      ) : (
        <div className="card empty">
          <ClipboardCheck size={24} />
          <strong>尚未打开订单</strong>
          <span>输入订单号查询，或从产品试算开始模拟投保。</span>
          <button className="button primary" onClick={quote}>
            前往试算
          </button>
        </div>
      )}
    </>
  )
}
