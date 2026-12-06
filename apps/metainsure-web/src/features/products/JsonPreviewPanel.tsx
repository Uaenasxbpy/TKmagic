import { Braces } from 'lucide-react'
import type { Config } from '../../types/domain'

export function JsonPreviewPanel({ config }: { config: Config }) {
  return (
    <section className="card">
      <div className="card-title">
        <span className="title-icon">
          <Braces size={17} />
        </span>
        <h3>配置 JSON</h3>
        <span className="card-count">UTF-8</span>
      </div>
      <pre className="json-view">{JSON.stringify(config, null, 2)}</pre>
    </section>
  )
}
