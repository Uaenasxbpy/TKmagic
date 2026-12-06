import { useEffect, useRef } from 'react'
import { ArrowRight, Calculator, FileCheck2, ReceiptText, SquareActivity, Workflow } from 'lucide-react'
import type { QuoteResult } from '../../types/domain'

const money = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' })

export function TokenList({ items, empty }: { items: string[]; empty: string }) {
  return items?.length ? (
    <div className="quote-tags">
      {items.map((item, i) => (
        <code key={i}>{item}</code>
      ))}
    </div>
  ) : (
    <span className="quote-muted">{empty}</span>
  )
}

export function QuoteResultCard({ result, onApply }: { result?: QuoteResult; onApply: () => void }) {
  const section = useRef<HTMLElement>(null)
  useEffect(() => {
    if (result && window.matchMedia('(max-width:800px)').matches) {
      section.current?.scrollIntoView({ block: 'start' })
    }
  }, [result])

  return (
    <section ref={section} className="card result-card" aria-label="试算结果">
      <div className="card-title">
        <span className="title-icon">
          <ReceiptText size={17} />
        </span>
        <h3>试算结果</h3>
      </div>
      {result ? (
        <>
          <div className="quote-total" role="status">
            <span>最终保费</span>
            <strong>{money.format(result.finalPremium)}</strong>
            <small>
              配置 v{result.configVersion} · {result.configSource}
            </small>
          </div>
          <div className="quote-lines">
            <div>
              <span>基础费率</span>
              <b>{result.baseRate}</b>
            </div>
            <div>
              <span>原始保费</span>
              <b>{money.format(result.rawPremium)}</b>
            </div>
            {result.discounts?.map((discount, index) => (
              <div className="discount-line" key={index}>
                <span>
                  优惠金额
                  <small>
                    {discount.hook} · × {discount.multiplier}
                  </small>
                </span>
                <b>−{money.format(discount.amount)}</b>
              </div>
            ))}
            {result.rateDegraded && <p className="quote-warning">本次按配置的默认费率降级试算。</p>}
          </div>
          <div className="quote-audit">
            <h4>
              <FileCheck2 size={14} />
              已执行校验
            </h4>
            <TokenList items={result.executedValidators} empty="无通用校验" />
            <h4>
              <Workflow size={14} />
              已执行扩展
            </h4>
            <TokenList items={result.appliedHooks} empty="无扩展执行" />
          </div>
          <div className="quote-trace">
            <SquareActivity size={13} />
            <span>试算 Trace ID</span>
            <code>{result.traceId}</code>
          </div>
          <div className="quote-action">
            <button className="button primary" onClick={onApply}>
              按本次试算投保
              <ArrowRight size={15} />
            </button>
          </div>
        </>
      ) : (
        <div className="quote-empty">
          <span>
            <Calculator size={25} />
          </span>
          <strong>等待试算</strong>
          <p>提交投保信息后，可查看保费明细与执行记录。</p>
        </div>
      )}
    </section>
  )
}
