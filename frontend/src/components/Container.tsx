import type { ReactNode } from 'react'

/**
 * 페이지 본문 컨테이너. 본문 폭은 1248px(`--container`)이고 좌우에 항상 24px을 남긴다.
 * 최대 폭에 여백 48px을 더해 두어야 넓은 화면에서 본문이 정확히 1248px이 된다.
 */
function Container({ children, className = '' }: { children: ReactNode; className?: string }) {
  return (
    <div className={`mx-auto w-full max-w-[calc(var(--container)+48px)] px-6 ${className}`}>{children}</div>
  )
}

export default Container
