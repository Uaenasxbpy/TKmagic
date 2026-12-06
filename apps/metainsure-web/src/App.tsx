import { useEffect, useRef, useState } from 'react'
import {
  Activity,
  ArrowUpRight,
  Box,
  Braces,
  Calculator,
  Check,
  ChevronRight,
  CircleAlert,
  ClipboardCheck,
  FileClock,
  FileJson2,
  HeartPulse,
  Layers3,
  LayoutDashboard,
  Menu,
  PanelLeft,
  Plus,
  RefreshCw,
  Shield,
  ShieldCheck,
  SquareActivity,
  X,
} from 'lucide-react'
import { ApiError, explain, productApi } from './api'
import { loadProducts, samples, saveProducts } from './assets/samples'
import { EmptyState } from './components/EmptyState'
import { OrderWorkspace } from './features/orders/OrderWorkspace'
import { loadLastOrderNo, rememberOrderNo } from './features/orders/orderStorage'
import { JsonPreviewPanel } from './features/products/JsonPreviewPanel'
import { OverviewPanel } from './features/products/OverviewPanel'
import { OpenProductDialog, PublishConfigDialog, RollbackVersionDialog } from './features/products/ProductDialogs'
import { VersionHistoryPanel } from './features/products/VersionHistoryPanel'
import { QuoteWorkspace } from './features/quote/QuoteWorkspace'
import type { Active, Product, Version } from './types/domain'

const navigation = [
  { key: 'overview', name: '配置概览', icon: LayoutDashboard, hint: '查看产品的字段、规则与费率配置。' },
  { key: 'quote', name: '保费试算', icon: Calculator, hint: '填写投保信息，查看生效配置计算的保费及优惠。' },
  { key: 'orders', name: '订单与支付', icon: ClipboardCheck, hint: '按投保单号查询核保、模拟支付与保单签发进度。' },
  { key: 'history', name: '版本记录', icon: FileClock, hint: '查看产品的发布历史，或恢复已归档的配置。' },
  { key: 'json', name: '配置 JSON', icon: Braces, hint: '查看产品配置的完整结构与字段值。' },
] as const

type Page = (typeof navigation)[number]['key']
interface ViewState {
  code: string
  active?: Active
  versions?: Version[]
  traceId?: string
  activeError?: string
  versionsError?: string
}

function readInitialPage(): Page {
  const hash = window.location.hash.replace(/^#/, '')
  return navigation.some(n => n.key === hash) ? (hash as Page) : 'overview'
}

function upsert(items: Product[], p: Product) {
  const { productCode, productName } = p
  const existing = items.find(item => item.productCode === productCode)
  if (existing && (!productName || existing.productName === productName)) return items
  if (existing) return items.map(item => (item === existing ? { productCode, productName } : item))
  return [...items, { productCode, productName }]
}

export function App() {
  const [products, setProducts] = useState(loadProducts)
  const [code, setCode] = useState(samples[0].productCode)
  const [page, setPage] = useState<Page>(readInitialPage)
  const [orderNo, setOrderNo] = useState(loadLastOrderNo)
  const [view, setView] = useState<ViewState>()
  const [refresh, setRefresh] = useState(0)
  const [loading, setLoading] = useState(true)
  const [modal, setModal] = useState<'publish' | 'open' | Version | null>(null)
  const [mobileNav, setMobileNav] = useState(false)
  const [message, setMessage] = useState('')
  const mobileClose = useRef<HTMLButtonElement>(null)
  const mobileMenu = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    saveProducts(products)
  }, [products])

  useEffect(() => {
    if (window.location.hash.replace(/^#/, '') !== page) {
      window.history.replaceState(null, '', '#' + page)
    }
  }, [page])

  useEffect(() => {
    const abort = new AbortController()
    setLoading(true)
    Promise.allSettled([productApi.active(code, abort.signal), productApi.versions(code, abort.signal)]).then(
      ([active, history]) => {
        if (abort.signal.aborted) return
        const next: ViewState = { code }
        if (active.status === 'fulfilled') {
          next.active = active.value.data
          next.traceId = active.value.traceId
          setProducts(items => upsert(items, next.active!.config))
        } else if (!(active.reason instanceof ApiError && active.reason.status === 404)) {
          next.activeError = explain(active.reason)
        }
        if (history.status === 'fulfilled') next.versions = history.value.data
        else next.versionsError = explain(history.reason)
        setView(next)
        setLoading(false)
      },
    )
    return () => abort.abort()
  }, [code, refresh])

  useEffect(() => {
    if (!mobileNav) return
    mobileClose.current?.focus()
    function onKey(e: KeyboardEvent) {
      if (e.key === 'Escape') {
        setMobileNav(false)
        mobileMenu.current?.focus()
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [mobileNav])

  const current = view?.code === code ? view : undefined
  const sample = samples.find(p => p.productCode === code)
  const active = current?.active
  const config = active?.config || sample
  const name = config?.productName || products.find(p => p.productCode === code)?.productName || code
  const ProductIcon = code === samples[0].productCode ? HeartPulse : code === samples[1].productCode ? ShieldCheck : Box
  const navItem = navigation.find(item => item.key === page)!
  const unavailable = Boolean(current?.activeError || current?.versionsError)
  const serviceStatus = loading ? '正在查询' : unavailable ? '接口异常' : '接口已连接'
  const status = active ? '生效配置' : sample ? '样本预览' : '产品配置'
  const problematic = active?.source.startsWith('FALLBACK')

  function choose(productCode: string) {
    setCode(productCode)
    setMobileNav(false)
    setMessage('')
    setPage(p => (p === 'quote' ? p : 'overview'))
  }

  function onMutation(version: Version, rolledBack: boolean) {
    setProducts(items => upsert(items, version))
    setCode(version.productCode)
    setView(undefined)
    setLoading(true)
    setRefresh(n => n + 1)
    setModal(null)
    setMessage((rolledBack ? '回滚成功，当前生效版本为 ' : '发布成功，当前生效版本为 ') + 'v' + version.version + '。')
  }

  return (
    <div className="shell">
      {mobileNav && <button className="nav-shade" tabIndex={-1} aria-label="关闭导航" onClick={() => setMobileNav(false)} />}
      <aside id="sidebar" className={'sidebar ' + (mobileNav ? 'open' : '')}>
        <div className="brand">
          <span className="brand-mark">
            <Layers3 size={25} strokeWidth={2.4} />
          </span>
          <div>
            <strong>保险产品工厂</strong>
            <span>MetaInsure</span>
          </div>
          <button
            ref={mobileClose}
            className="mobile-close icon-button"
            onClick={() => setMobileNav(false)}
            aria-label="关闭导航"
          >
            <X size={18} />
          </button>
        </div>
        <nav>
          <div className="side-label">工作空间</div>
          {navigation.map(({ key, name: itemName, icon: Icon }) => (
            <button
              className={'nav-item ' + (page === key ? 'active' : '')}
              key={key}
              aria-current={page === key ? 'page' : undefined}
              onClick={() => {
                setPage(key)
                setMobileNav(false)
              }}
            >
              <Icon size={17} />
              <span>{itemName}</span>
              {page === key && <ChevronRight size={14} />}
            </button>
          ))}
        </nav>
        <div className="side-products">
          <div className="side-label">
            产品目录
            <button
              className="side-add"
              aria-label="按编码打开产品"
              title="按编码打开产品"
              onClick={() => {
                setMobileNav(false)
                setModal('open')
              }}
            >
              <Plus size={14} />
            </button>
          </div>
          {products.map(p => {
            const Icon = p.productCode === samples[0].productCode ? HeartPulse : p.productCode === samples[1].productCode ? ShieldCheck : Box
            return (
              <button
                className={'product-link ' + (p.productCode === code ? 'selected' : '')}
                key={p.productCode}
                aria-pressed={p.productCode === code}
                onClick={() => choose(p.productCode)}
              >
                <Icon size={16} />
                <span>{p.productName || p.productCode}</span>
              </button>
            )
          })}
        </div>
        <div className="side-bottom">
          <Activity size={17} />
          <div>
            <strong>平台服务</strong>
            <span>
              <i className={'dot ' + (unavailable ? 'warn' : '')} />
              {serviceStatus}
            </span>
          </div>
        </div>
      </aside>
      <div className="main">
        <header className="topbar">
          <div className="breadcrumbs">
            <button
              ref={mobileMenu}
              className="mobile-menu icon-button"
              aria-label="打开导航"
              aria-expanded={mobileNav}
              aria-controls="sidebar"
              onClick={() => setMobileNav(true)}
            >
              <Menu size={20} />
            </button>
            <PanelLeft size={16} className="desktop-icon" />
            <span>产品工厂</span>
            <ChevronRight size={12} />
            <b>{navItem.name}</b>
          </div>
          <a className="docs-link" href="/swagger-ui/index.html" target="_blank" rel="noreferrer">
            <FileJson2 size={15} />
            接口文档
            <ArrowUpRight size={13} />
          </a>
        </header>
        <main>
          <div className="page-heading">
            <div>
              <h1>{navItem.name}</h1>
              <p>{navItem.hint}</p>
            </div>
            {page !== 'orders' && (
              <div className="heading-actions">
                <button className="button" disabled={loading} onClick={() => setRefresh(n => n + 1)}>
                  <RefreshCw size={15} className={loading ? 'spin' : ''} />
                  刷新
                </button>
                <button className="button primary" onClick={() => setModal('publish')}>
                  <Plus size={17} />
                  发布配置
                </button>
              </div>
            )}
          </div>
          {message && (
            <div className="notice success" role="status">
              <Check size={16} />
              <span>{message}</span>
              <button aria-label="关闭提示" className="icon-button" onClick={() => setMessage('')}>
                <X size={14} />
              </button>
            </div>
          )}
          {current?.activeError && page !== 'orders' && (
            <div className="notice error" role="alert">
              <CircleAlert size={16} />
              <span>{current.activeError}</span>
            </div>
          )}
          {page !== 'quote' && page !== 'orders' && (
            <section className="hero">
              <div className="hero-content">
                <div className="hero-kicker">
                  <span className="hero-icon">
                    <ProductIcon size={17} />
                  </span>
                  当前产品
                </div>
                <h2>{name}</h2>
                <code className="product-code">{code}</code>
                <div className="hero-meta">
                  <span className="hero-status">
                    <i />
                    {status}
                  </span>
                  <span className="hero-divider" />
                  <span>
                    {active ? '版本 v' + active.version : loading ? '查询中…' : current?.activeError ? '生效状态未知' : '尚未发布'}
                  </span>
                  {active && (
                    <>
                      <span className="hero-divider" />
                      <code className={problematic ? 'fallback-source' : ''}>{active.source}</code>
                    </>
                  )}
                </div>
              </div>
              <div className="hero-art" aria-hidden="true">
                <div className="art-grid" />
                <div className="orbit orbit-one" />
                <div className="orbit orbit-two" />
                <div className="art-stack">
                  <i />
                  <i />
                  <i />
                  <div>
                    <Shield size={58} strokeWidth={1.2} />
                    <Plus size={20} strokeWidth={2.2} />
                  </div>
                </div>
              </div>
            </section>
          )}
          {page === 'orders' ? (
            <OrderWorkspace
              orderNo={orderNo}
              choose={n => {
                setOrderNo(n)
                rememberOrderNo(n)
              }}
              quote={() => setPage('quote')}
            />
          ) : page === 'quote' ? (
            <QuoteWorkspace
              key={code}
              code={code}
              name={name}
              refresh={refresh}
              onOrder={order => {
                setOrderNo(order.orderNo)
                rememberOrderNo(order.orderNo)
                setMessage('')
                setPage('orders')
              }}
            />
          ) : page === 'history' ? (
            current?.versionsError ? (
              <div className="notice error" role="alert">
                {current.versionsError}
              </div>
            ) : current?.versions ? (
              <VersionHistoryPanel versions={current.versions} rollback={setModal} />
            ) : (
              <div className="card">
                <EmptyState title="正在查询版本记录…" />
              </div>
            )
          ) : config ? (
            page === 'overview' ? (
              <OverviewPanel key={code} config={config} showJson={() => setPage('json')} />
            ) : (
              <JsonPreviewPanel config={config} />
            )
          ) : (
            <div className="card">
              <EmptyState
                title={loading ? '正在查询产品配置…' : current?.activeError ? '暂时无法读取配置' : '此产品暂无生效配置'}
                detail={loading || current?.activeError ? undefined : '可以通过「发布配置」创建首个版本。'}
              />
            </div>
          )}
          {current?.traceId && page !== 'quote' && page !== 'orders' && (
            <div className="trace">
              <SquareActivity size={13} />
              <span>Trace ID</span>
              <code>{current.traceId}</code>
            </div>
          )}
        </main>
      </div>
      {modal === 'publish' && (
        <PublishConfigDialog config={config} productCode={code} close={() => setModal(null)} done={v => onMutation(v, false)} />
      )}
      {modal === 'open' && (
        <OpenProductDialog
          close={() => setModal(null)}
          submit={c => {
            setProducts(items => upsert(items, { productCode: c, productName: '' }))
            choose(c)
            setModal(null)
            setRefresh(n => n + 1)
          }}
        />
      )}
      {modal && typeof modal === 'object' && (
        <RollbackVersionDialog target={modal} close={() => setModal(null)} done={v => onMutation(v, true)} />
      )}
    </div>
  )
}
