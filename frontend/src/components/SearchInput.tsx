import { useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { CloseIcon, SearchIcon } from './Icons'

/** 디자인 시스템 `SearchInput`(`hg-field`). 정의는 `styles/ds.css`. */
function SearchInput({
  value,
  placeholder,
  onChange,
  className,
}: {
  value: string
  placeholder?: string
  onChange: (value: string) => void
  className?: string
}) {
  const { t } = useTranslation()
  const inputRef = useRef<HTMLInputElement>(null)

  return (
    <div className={`hg-field ${className ?? ''}`}>
      <SearchIcon />
      <input
        ref={inputRef}
        type="search"
        value={value}
        placeholder={placeholder}
        aria-label={placeholder}
        onChange={(e) => onChange(e.target.value)}
      />
      {value && (
        <button
          type="button"
          className="hg-icon-btn"
          aria-label={t('common.a11yClear')}
          onClick={() => {
            onChange('')
            // 지우면 이 버튼이 사라진다. 초점을 입력칸에 돌려놓지 않으면 키보드 사용자가 자리를 잃는다.
            inputRef.current?.focus()
          }}
        >
          <CloseIcon />
        </button>
      )}
    </div>
  )
}

export default SearchInput
