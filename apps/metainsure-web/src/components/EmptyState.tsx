import { FileClock } from 'lucide-react'

export function EmptyState({ title, detail }: { title: string; detail?: string }) {
  return (
    <div className="empty">
      <FileClock size={22} />
      <strong>{title}</strong>
      {detail && <span>{detail}</span>}
    </div>
  )
}
