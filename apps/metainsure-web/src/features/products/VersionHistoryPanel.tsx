import { CheckCheck, FileClock, RotateCcw } from 'lucide-react'
import { EmptyState } from '../../components/EmptyState'
import type { Version } from '../../types/domain'

const statusText = { PUBLISHED: '生效中', ARCHIVED: '已归档', DRAFT: '草稿' }

export function VersionHistoryPanel({ versions, rollback }: { versions: Version[]; rollback: (v: Version) => void }) {
  return (
    <section className="card">
      <div className="card-title">
        <span className="title-icon">
          <FileClock size={17} />
        </span>
        <h3>产品版本</h3>
        <span className="card-count">共 {versions.length} 版</span>
      </div>
      {versions.length ? (
        <div className="scroll-table">
          <table>
            <thead>
              <tr>
                <th>版本</th>
                <th>状态</th>
                <th>创建时间</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {versions.map(v => (
                <tr key={v.version}>
                  <td>
                    <strong className="mono">v{v.version}</strong>
                  </td>
                  <td>
                    <span className={'status ' + (v.status === 'PUBLISHED' ? 'live' : '')}>
                      {statusText[v.status] || v.status}
                    </span>
                  </td>
                  <td>{v.createdAt?.replace('T', ' ').slice(0, 19) || '—'}</td>
                  <td>
                    {v.status !== 'PUBLISHED' ? (
                      <button className="text-button" onClick={() => rollback(v)}>
                        <RotateCcw size={13} />
                        回滚
                      </button>
                    ) : (
                      <span className="quiet">
                        <CheckCheck size={14} />
                        当前版本
                      </span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <EmptyState title="暂无发布记录" detail="首次发布后，可以在此查看和回滚历史版本。" />
      )}
    </section>
  )
}
