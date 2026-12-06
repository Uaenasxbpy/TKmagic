import { useEffect, useRef, type ReactNode } from 'react'
import { X } from 'lucide-react'

export function Dialog({
  title,
  busy = false,
  close,
  children,
  wide = false,
}: {
  title: string
  busy?: boolean
  close: () => void
  children: ReactNode
  wide?: boolean
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])

  return (
    <dialog
      ref={ref}
      className={wide ? 'dialog wide' : 'dialog'}
      aria-labelledby="dialog-heading"
      onCancel={e => {
        e.preventDefault()
        if (!busy) close()
      }}
    >
      <header className="dialog-header">
        <h2 id="dialog-heading">{title}</h2>
        <button type="button" className="icon-button" disabled={busy} onClick={close} aria-label="关闭">
          <X size={18} />
        </button>
      </header>
      {children}
    </dialog>
  )
}
