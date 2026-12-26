import type { ReactNode } from 'react'

/**
 * 디자인 시스템 아이콘. 20px 칸에 1.7px 선으로 그린다. 문자(`‹` `×` `→`)는 글꼴마다 모양과 높이가
 * 달라 아이콘으로 쓰지 않는다. 뜻은 감싸는 버튼의 글자나 `aria-label`이 맡으므로 항상 숨긴다.
 */
function Icon({ children, className }: { children: ReactNode; className?: string }) {
  return (
    <svg
      viewBox="0 0 20 20"
      width="20"
      height="20"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      aria-hidden="true"
      className={`flex-none ${className ?? ''}`}
    >
      {children}
    </svg>
  )
}

export const ArrowLeftIcon = () => (
  <Icon>
    <path d="M17 10H4M9 4.5 3.5 10 9 15.5" />
  </Icon>
)

export const ArrowRightIcon = () => (
  <Icon>
    <path d="M3 10h13M11 4.5 16.5 10 11 15.5" />
  </Icon>
)

export const CloseIcon = () => (
  <Icon>
    <path d="m5 5 10 10M15 5 5 15" />
  </Icon>
)

export const SearchIcon = () => (
  <Icon>
    <circle cx="9" cy="9" r="5.8" />
    <path d="m13.3 13.3 4 4" />
  </Icon>
)

export const ThemeIcon = () => (
  <Icon>
    <circle cx="10" cy="10" r="7.6" />
    <path d="M10 2.4a7.6 7.6 0 0 1 0 15.2z" fill="currentColor" stroke="none" />
  </Icon>
)

/** 접고 펴는 `details`의 표시. 접혀 있으면 더하기, 펼치면 빼기다. `details`에 `group`을 준다. */
export const DetailsIcon = () => (
  <Icon className="text-accent-text">
    <path d="M3 10h14" />
    <path d="M10 3v14" className="group-open:hidden" />
  </Icon>
)
