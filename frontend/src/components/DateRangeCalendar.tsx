import { useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ArrowLeftIcon, ArrowRightIcon } from './Icons'
import { MAX_NIGHTS, addDays, isSameDay, nightsBetween, parseIsoDate, toIsoDate, today } from '../lib/tripDates'

/**
 * 날짜 범위 선택 캘린더(S3). `duration` enum을 대체한다(ADR-020).
 *
 * <p><b>직접 만든 이유</b>: 네이티브 `input[type=date]`는 값이 하나뿐이라 범위를 표현할 수 없고,
 * 두 개를 나란히 두면 "종료일이 시작일보다 앞" 같은 상태를 사용자가 만들 수 있다. 한 그리드에서
 * 두 번 누르게 하면 그 상태 자체가 생기지 않는다(Browser Compatibility §2.9).
 *
 * <p>한 달만 보여준다 — 프로토타입과 같다. 두 달을 나란히 놓으면 폼 안에서 셀이 뭉개진다.
 *
 * <p>달력은 늘 펼쳐 두지 않는다. 화면을 통째로 차지해 나머지 선택이 스크롤 아래로 밀린다. 두 칸이
 * 고른 날짜를 보여주고, 누르면 펼쳐지고, 종료일을 고르면 접힌다.
 */
function DateRangeCalendar({
  start,
  end,
  onChange,
}: {
  start: string | null
  end: string | null
  onChange: (start: string | null, end: string | null) => void
}) {
  const { t, i18n } = useTranslation()
  const min = today()
  const [open, setOpen] = useState(false)
  const endSlotRef = useRef<HTMLButtonElement>(null)
  const [cursor, setCursor] = useState(() => {
    // `new Date("2026-05-01")`은 UTC로 해석돼 시간대에 따라 하루 어긋난다 — parseIsoDate를 쓴다.
    const anchor = parseIsoDate(start) ?? min
    return new Date(anchor.getFullYear(), anchor.getMonth(), 1)
  })
  // 시작일만 고른 상태에서 마우스를 올린 날까지를 미리 칠해준다 — 몇 박이 되는지 누르기 전에 보인다.
  const [hovered, setHovered] = useState<Date | null>(null)

  const startDate = parseIsoDate(start)
  const endDate = parseIsoDate(end)
  const previewEnd = endDate ?? (startDate && hovered && hovered > startDate ? hovered : null)

  const weekdays = useMemo(() => {
    // 요일 이름을 직접 갖지 않고 Intl에서 얻는다 — 언어를 늘려도 이 컴포넌트는 그대로다.
    const formatter = new Intl.DateTimeFormat(i18n.language, { weekday: 'short' })
    return Array.from({ length: 7 }, (_, i) => formatter.format(new Date(2024, 0, 7 + i)))
  }, [i18n.language])

  function select(day: Date) {
    if (!startDate || endDate) {
      onChange(toIsoDate(day), null)
      return
    }
    // 시작일보다 앞을 누르면 "범위 축소"가 아니라 "다시 고르기"로 읽는 편이 자연스럽다.
    if (day < startDate || nightsBetween(startDate, day) > MAX_NIGHTS) {
      onChange(toIsoDate(day), null)
      return
    }
    onChange(toIsoDate(startDate), toIsoDate(day))
    setOpen(false)
    // 달력이 접히면 방금 누른 날짜 버튼이 사라지므로 초점을 종료일 칸으로 옮긴다.
    endSlotRef.current?.focus()
  }

  const dateFormat = new Intl.DateTimeFormat(i18n.language, { month: 'short', day: 'numeric' })
  const choosingEnd = startDate !== null && endDate === null

  return (
    <div>
      <div className="hg-date">
        <button
          type="button"
          aria-expanded={open}
          className={open && !choosingEnd ? 'hg-date-active' : undefined}
          onClick={() => setOpen((v) => !v)}
        >
          <small>{t('recommendInput.startDate')}</small>
          {startDate ? dateFormat.format(startDate) : t('recommendInput.pickDate')}
        </button>
        <button
          ref={endSlotRef}
          type="button"
          aria-expanded={open}
          className={open && choosingEnd ? 'hg-date-active' : undefined}
          onClick={() => setOpen((v) => !v)}
        >
          <small>{t('recommendInput.endDate')}</small>
          {endDate ? dateFormat.format(endDate) : t('recommendInput.pickDate')}
        </button>
      </div>

      {open && (
        <div className="hg-cal">
          <div className="hg-cal-head">
            <button
              type="button"
              className="hg-icon-btn"
              aria-label={t('calendar.prevMonth')}
              onClick={() => setCursor(new Date(cursor.getFullYear(), cursor.getMonth() - 1, 1))}
              disabled={cursor <= new Date(min.getFullYear(), min.getMonth(), 1)}
            >
              <ArrowLeftIcon />
            </button>
            <span aria-live="polite">
              {new Intl.DateTimeFormat(i18n.language, { year: 'numeric', month: 'long' }).format(cursor)}
            </span>
            <button
              type="button"
              className="hg-icon-btn"
              aria-label={t('calendar.nextMonth')}
              onClick={() => setCursor(new Date(cursor.getFullYear(), cursor.getMonth() + 1, 1))}
            >
              <ArrowRightIcon />
            </button>
          </div>

          <div className="hg-cal-grid" onMouseLeave={() => setHovered(null)}>
            {weekdays.map((name) => (
              <span key={name}>{name}</span>
            ))}
            {monthCells(cursor).map((day, index) =>
              day === null ? (
                <span key={`empty-${index}`} />
              ) : (
                <button
                  key={day.getTime()}
                  type="button"
                  disabled={day < min}
                  onClick={() => select(day)}
                  onMouseEnter={() => setHovered(day)}
                  onFocus={() => setHovered(day)}
                  aria-pressed={
                    (startDate !== null && isSameDay(day, startDate)) || (endDate !== null && isSameDay(day, endDate))
                  }
                  className={
                    startDate !== null && previewEnd !== null && day > startDate && day < previewEnd
                      ? 'hg-in-range'
                      : undefined
                  }
                >
                  {day.getDate()}
                </button>
              ),
            )}
          </div>
        </div>
      )}
    </div>
  )
}

/** 앞쪽 빈칸 + 그 달의 날짜들. 주 시작은 일요일. */
function monthCells(month: Date): (Date | null)[] {
  const first = new Date(month.getFullYear(), month.getMonth(), 1)
  const daysInMonth = new Date(month.getFullYear(), month.getMonth() + 1, 0).getDate()
  const cells: (Date | null)[] = Array.from({ length: first.getDay() }, () => null)
  for (let d = 0; d < daysInMonth; d += 1) {
    cells.push(addDays(first, d))
  }
  return cells
}

export default DateRangeCalendar
