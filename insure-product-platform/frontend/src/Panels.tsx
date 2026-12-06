import { useState } from 'react'
import { ArrowRight, Braces, Cable, CheckCheck, ChevronRight, Code2, FileClock, Grid2X2, ListChecks, Network, RotateCcw, SlidersHorizontal, Workflow } from 'lucide-react'
import type { Config, Version } from './data'

const pages = [
  { id: 'fields', name: '界面字段', unit: '个字段', icon: Grid2X2, tone: 'green' },
  { id: 'validators', name: '校验规则', unit: '条规则', icon: ListChecks, tone: 'ochre' },
  { id: 'mappings', name: '下游系统', unit: '个系统', icon: Network, tone: 'blue' },
  { id: 'hooks', name: '扩展点', unit: '个扩展', icon: Workflow, tone: 'purple' },
] as const
type Panel = typeof pages[number]['id']

export function Overview({ config, showJson }: { config: Config; showJson: () => void }) {
  // 指标和详情都从同一份配置推导，使样本预览与生效配置复用同一展示路径。
  const [panel, setPanel] = useState<Panel>('fields')
  const mappings = Object.entries(config.downstreamMapping || {})
  const rules = config.validators?.filter(Boolean) || []
  const hooks = config.customExtHooks?.filter(Boolean) || []
  const counts = { fields: config.uiFields.length, validators: rules.length, mappings: mappings.length, hooks: hooks.length }
  const selected = pages.find(p => p.id === panel)!
  return <>
    <div className="metrics" aria-label="配置区块">
      {pages.map(({ id, name, icon: Icon, tone }) => <button className={'metric ' + (panel === id ? 'chosen' : '')}
        key={id} aria-pressed={panel === id} onClick={() => setPanel(id)}>
        <span className={'metric-icon ' + tone}><Icon size={19} /></span>
        <span className="metric-body"><span>{name}</span><strong>{counts[id]}</strong></span>
        <ChevronRight className="metric-arrow" size={15} />
      </button>)}
    </div>
    <div className="overview-grid">
      <section className="card detail-card" aria-label={selected.name}>
        <div className="card-title"><span className="title-icon"><selected.icon size={17} /></span>
          <h3>{selected.name}</h3><span className="card-count">{counts[panel]} {selected.unit}</span>
        </div>
        {panel === 'fields' && <div className="scroll-table"><table><thead><tr><th>字段名称</th><th>组件</th><th>必填</th><th>适用端</th></tr></thead>
          <tbody>{config.uiFields.map((f, i) => <tr key={i}><td><strong>{f.label || f.fieldKey}</strong><small>{f.fieldKey}</small></td>
            <td><code className="mini-code">{f.componentType}</code></td><td>{f.required ? '是' : '否'}</td><td><div className="tags">{f.terminals?.map(t => <span key={t}>{t}</span>)}</div></td></tr>)}</tbody>
        </table></div>}
        {panel === 'validators' && (rules.length ? <div className="scroll-table"><table><thead><tr><th>关联字段</th><th>规则</th><th>错误提示</th></tr></thead>
          <tbody>{rules.map((r, i) => <tr key={i}><td><code>{r.fieldKey}</code></td><td><code className="mini-code">{r.ruleType}</code></td><td>{r.errorMsg}</td></tr>)}</tbody>
        </table></div> : <Empty title="暂无校验规则" />)}
        {panel === 'mappings' && (mappings.length ? <div className="mapping-list">{mappings.map(([system, fields]) =>
          <div key={system}><h4><Cable size={14} />{system}</h4>{Object.entries(fields || {}).map(([source, target]) =>
            <p key={source}><code>{source}</code><ArrowRight size={12} /><code>{target}</code></p>)}</div>)}</div> : <Empty title="暂无下游字段映射" />)}
        {panel === 'hooks' && (hooks.length ? <div className="mapping-list">{hooks.map(h => <p key={h}><Code2 size={15} /><code>{h}</code></p>)}</div> : <Empty title="此配置未声明扩展点" />)}
      </section>
      <section className="card rate-card">
        <div className="card-title"><span className="title-icon"><SlidersHorizontal size={17} /></span><h3>费率配置</h3></div>
        <div className="rate-content"><span>费率公式</span><pre>{config.rateConfig.formula}</pre>
          <div className="rate-row"><span>默认费率</span><strong>{config.rateConfig.defaultRate ?? '—'}</strong></div>
        </div>
        <button className="card-link" onClick={showJson}><Braces size={14} />查看完整 JSON<ArrowRight size={14} /></button>
      </section>
    </div>
  </>
}

export function Empty({ title, detail }: { title: string; detail?: string }) {
  return <div className="empty"><FileClock size={22} /><strong>{title}</strong>{detail && <span>{detail}</span>}</div>
}

const statusText = { PUBLISHED: '生效中', ARCHIVED: '已归档', DRAFT: '草稿' }
export function History({ versions, rollback }: { versions: Version[]; rollback: (v: Version) => void }) {
  return <section className="card"><div className="card-title"><span className="title-icon"><FileClock size={17} /></span><h3>产品版本</h3><span className="card-count">共 {versions.length} 版</span></div>
    {versions.length ? <div className="scroll-table"><table><thead><tr><th>版本</th><th>状态</th><th>创建时间</th><th>操作</th></tr></thead>
      <tbody>{versions.map(v => <tr key={v.version}><td><strong className="mono">v{v.version}</strong></td>
        <td><span className={'status ' + (v.status === 'PUBLISHED' ? 'live' : '')}>{statusText[v.status] || v.status}</span></td>
        <td>{v.createdAt?.replace('T', ' ').slice(0, 19) || '—'}</td><td>{v.status !== 'PUBLISHED'
          ? <button className="text-button" onClick={() => rollback(v)}><RotateCcw size={13} />回滚</button>
          : <span className="quiet"><CheckCheck size={14} />当前版本</span>}</td></tr>)}</tbody>
    </table></div> : <Empty title="暂无发布记录" detail="首次发布后，可以在此查看和回滚历史版本。" />}
  </section>
}

export function JsonView({ config }: { config: Config }) {
  return <section className="card"><div className="card-title"><span className="title-icon"><Braces size={17} /></span><h3>配置 JSON</h3>
    <span className="card-count">UTF-8</span></div><pre className="json-view">{JSON.stringify(config, null, 2)}</pre></section>
}
