import type { ReactNode } from 'react'

/**
 * 결과가 없거나 오류가 났을 때의 안내(`hg-status`). 제목에 무슨 일인지, 설명에 무엇을 하면 되는지
 * 쓰고, `children`에 그 일을 하는 버튼을 넣는다.
 */
function Status({
  title,
  description,
  error,
  children,
}: {
  title: string
  description?: string
  error?: boolean
  children?: ReactNode
}) {
  return (
    <div className={`hg-status ${error ? 'hg-status-error' : ''}`} role={error ? 'alert' : undefined}>
      <h2>{title}</h2>
      {description && <p>{description}</p>}
      {children && <div className="hg-status-actions">{children}</div>}
    </div>
  )
}

export default Status
