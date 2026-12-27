import { useEffect, useState, type ReactNode } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import Tag from '../components/Tag'
import { Button } from '../components/Button'
import DateRangeCalendar from '../components/DateRangeCalendar'
import { ArrowRightIcon } from '../components/Icons'
import { useHubs } from '../hooks/useHubs'
import { useRegions } from '../hooks/useRegions'
import { useLanguage } from '../context/LanguageContext'
import { errorDescription } from '../lib/errorDescription'
import { isPastTrip, parseIsoDate, tripLengthLabel } from '../lib/tripDates'
import { DIFFICULTY_DESC_KEY, type Difficulty, type Interest } from '../types/course'
import { useMetaOptions } from '../hooks/useMetaOptions'
import { heroPhotoOf } from '../lib/heroPhoto'

/**
 * 거점까지 어떻게 가는지. 프로토타입에는 없지만 <b>지우지 않는다</b> — 서울·부산에서 출발하는
 * 외국인 관광객에게 "여기서 갈 수 있는가"는 거점 선택의 실제 판단 근거이고, Hub-and-Spoke
 * 설계의 근간이다(ADR-019). 프로토타입 어휘에 맞춰 작은 보조 문구로만 둔다.
 *
 * 키는 hub.code다 — 표시명은 요청 언어로 바뀌므로 식별자로 쓸 수 없다.
 */
const HUB_ACCESS: Record<string, { en: string; ko: string }> = {
  ANDONG: {
    en: 'Train from Cheongnyangni (Seoul) to Andong Station, about 3h — or express bus from Seoul, about 3.5h.',
    ko: '서울 청량리에서 안동역까지 기차로 약 3시간 — 또는 서울에서 고속버스로 약 3시간 30분.',
  },
  DONGDAEGU: {
    en: 'KTX/SRT from Seoul to Dongdaegu Station, about 1h50m — the fastest way into the region.',
    ko: '서울에서 동대구역까지 KTX/SRT로 약 1시간 50분 — 이 지역으로 가는 가장 빠른 방법입니다.',
  },
  POHANG: {
    en: 'Direct KTX from Seoul to Pohang Station, about 2h15m.',
    ko: '서울에서 포항역까지 KTX 직통으로 약 2시간 15분.',
  },
  NORTH_INLAND: {
    en: 'Train or intercity bus to Yeongju Station, the inland region’s rail gateway, about 3h from Seoul.',
    ko: '내륙 지역의 철도 관문인 영주역까지 기차 또는 시외버스로, 서울에서 약 3시간.',
  },
}

/**
 * S3 추천 입력. PC는 왼쪽 색면에 제목과 사진, 오른쪽에 최대 640px의 입력이고, 휴대폰은 사진 없이
 * 한 줄로 쌓인다.
 *
 * <p>순서는 거점 → 지역 → 관심사 → 날짜 → 난이도다. <b>날짜가 뒤에 있는 것은 의도적이다</b> —
 * 무엇을 보고 싶은지 먼저 정하고 일정을 맞추는 순서이고, 캘린더가 위에 있으면 화면을 다 차지해
 * 나머지 선택이 접힌다.
 *
 * <p>기간은 칩이 아니라 날짜 범위다(ADR-020). 지역은 선택 사항인 다중선택이고, 비워 두면 거점
 * 주변 전체에서 코스가 짜인다(ADR-019).
 */
function RecommendInput() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const { hubs, loading: hubsLoading, error: hubsError, retry: retryHubs } = useHubs()
  // 관심사·난이도 선택지는 백엔드가 요청 언어로 해석해 내려준다(API 명세서 §2.3).
  const { meta, error: metaError, retry: retryMeta } = useMetaOptions()
  const { lang } = useLanguage()

  const [hubId, setHubId] = useState<number | null>(() => {
    const raw = searchParams.get('hub')
    return raw ? Number(raw) : null
  })
  // 고른 조건은 주소에 담겨 돌아온다. 지난 날짜는 달력에서 고를 수 없으니 버린다.
  const [[startDate, endDate], setDates] = useState<[string | null, string | null]>(() => {
    const start = searchParams.get('startDate')
    const end = searchParams.get('endDate')
    return start && end && parseIsoDate(start) && parseIsoDate(end) && !isPastTrip(start) ? [start, end] : [null, null]
  })
  // 지역 상세(S2)의 "이 지역 코스 추천받기"가 지역을 미리 채워 보낸다(ADR-019 결과 ④).
  const [regionIds, setRegionIds] = useState<number[]>(() => {
    const raw = searchParams.get('regions')
    return raw ? raw.split(',').map(Number).filter((n) => !Number.isNaN(n)) : []
  })
  // 프로토타입처럼 기본값을 미리 골라 둔다 — 난이도는 안 고르면 막히는 항목이 아니라 기본이 있는 항목이다.
  const [difficulty, setDifficulty] = useState<Difficulty>(
    () => (searchParams.get('difficulty') as Difficulty | null) ?? 'EASY',
  )
  const [interests, setInterests] = useState<Interest[]>(
    () => (searchParams.get('interests')?.split(',').filter(Boolean) ?? []) as Interest[],
  )

  const [photoFailed, setPhotoFailed] = useState(false)

  // 거점을 고르면 그 거점 소속 지역이 위로 온다 — 위치 권한 없이 선택을 돕는다(ADR-019 (3)).
  const { regions, error: regionsError, retry: retryRegions } = useRegions(hubId ?? undefined)

  // 화면에 놓인 순서대로 적는다. 목록을 받지 못한 항목은 고를 수 없으니 고르라고 하지 않고 따로 알린다.
  const missing = [
    hubId === null && { label: t('recommendInput.startingFrom'), failed: hubsError !== null },
    interests.length === 0 && { label: t('recommendInput.interests'), failed: metaError !== null },
    !(startDate && endDate) && { label: t('recommendInput.tripDates'), failed: false },
  ].filter((item) => item !== false)
  const toReload = missing.filter((item) => item.failed)
  const toChoose = missing.filter((item) => !item.failed)

  const params = new URLSearchParams()
  if (hubId !== null) params.set('hub', String(hubId))
  if (startDate && endDate) {
    params.set('startDate', startDate)
    params.set('endDate', endDate)
  }
  params.set('difficulty', difficulty)
  if (regionIds.length > 0) params.set('regions', regionIds.join(','))
  if (interests.length > 0) params.set('interests', interests.join(','))
  const conditions = params.toString()

  // 고를 때마다 주소에 적어 둔다. 다른 화면에 갔다가 브라우저 뒤로가기로 돌아와도 고른 값이 남는다.
  useEffect(() => {
    if (searchParams.toString() !== conditions) setSearchParams(conditions, { replace: true })
  }, [searchParams, conditions, setSearchParams])

  function toggleInterest(value: Interest) {
    setInterests((prev) => (prev.includes(value) ? prev.filter((v) => v !== value) : [...prev, value]))
  }

  function toggleRegion(value: number) {
    setRegionIds((prev) => (prev.includes(value) ? prev.filter((v) => v !== value) : [...prev, value]))
  }

  function handleSubmit() {
    navigate(`/recommend/results?${conditions}`)
  }

  const selectedHubAccess = HUB_ACCESS[hubs.find((h) => h.hubId === hubId)?.code ?? '']

  const photo = photoFailed ? undefined : heroPhotoOf(regions)

  return (
    <div className="screen-in @container flex flex-1 flex-col lg:flex-row">
      <section className="hg-band flex flex-col lg:flex-1">
        <div className="hg-gutter-left pt-7 pr-6 pb-11">
          <h1 className="hg-page-title">{t('recommendInput.title')}</h1>
          <p className="mt-5 max-w-[420px] text-lg/normal">{t('recommendInput.subtitle')}</p>
        </div>
        {/* 입력이 길어 사진도 그만큼 길어진다. 휴대폰에서는 입력을 아래로 밀어내므로 두지 않는다. */}
        <div className="hg-sleeve hg-sleeve-tall relative min-h-[600px] flex-1 max-lg:hidden">
          {photo && (
            <img
              src={photo}
              alt=""
              className="absolute inset-0 h-full w-full object-cover"
              onError={() => setPhotoFailed(true)}
            />
          )}
        </div>
      </section>

      <div className="min-w-0 px-6 pt-12 pb-24 lg:flex-[1.35] lg:pl-[clamp(24px,6vw,96px)]">
        <div className="max-w-[var(--container-form)]">
          <Field label={t('recommendInput.startingFrom')} hint={t('recommendInput.singleSelect')}>
            {hubsError ? (
              <ListError message={errorDescription(t, hubsError, 'recommendInput.hubsError')} onRetry={retryHubs} />
            ) : hubsLoading ? (
              <p className="text-text-soft">{t('recommendInput.loadingHubs')}</p>
            ) : (
              <>
                <div className="flex flex-wrap gap-2.5">
                  {hubs.map((hub) => (
                    <Tag key={hub.hubId} active={hubId === hub.hubId} onClick={() => setHubId(hub.hubId)}>
                      {hub.name}
                    </Tag>
                  ))}
                </div>
                {hubId !== null ? (
                  <p className="mt-4 text-[15px] text-text-soft">
                    {selectedHubAccess ? selectedHubAccess[lang] : t('recommendInput.gettingThereFallback')}
                  </p>
                ) : null}
              </>
            )}
          </Field>

          <Field label={t('recommendInput.regions')} hint={t('recommendInput.multiSelect')}>
            {regionsError ? (
              <ListError message={errorDescription(t, regionsError, 'recommendInput.regionsError')} onRetry={retryRegions} />
            ) : regions === null ? (
              <p className="text-text-soft">{t('common.loading')}</p>
            ) : (
              <div className="flex flex-wrap gap-2.5">
                {regions.map((region) => (
                  <Tag
                    key={region.regionId}
                    active={regionIds.includes(region.regionId)}
                    onClick={() => toggleRegion(region.regionId)}
                  >
                    {region.name}
                  </Tag>
                ))}
              </div>
            )}
          </Field>

          <Field label={t('recommendInput.interests')} hint={t('recommendInput.minOne')}>
            {metaError ? (
              <ListError message={errorDescription(t, metaError, 'recommendInput.interestsError')} onRetry={retryMeta} />
            ) : (
              <div className="flex flex-wrap gap-2.5">
                {(meta?.interests ?? []).map((opt) => (
                  <Tag
                    key={opt.code}
                    active={interests.includes(opt.code as Interest)}
                    onClick={() => toggleInterest(opt.code as Interest)}
                  >
                    {opt.label}
                  </Tag>
                ))}
              </div>
            )}
          </Field>

          <Field label={t('recommendInput.tripDates')} hint={t('recommendInput.requiredMark')}>
            <DateRangeCalendar
              start={startDate}
              end={endDate}
              onChange={(nextStart, nextEnd) => setDates([nextStart, nextEnd])}
            />
            {startDate && endDate ? (
              <p className="mt-4 font-semibold text-accent-text">
                {tripLengthLabel(t, startDate, endDate)}
              </p>
            ) : null}
          </Field>

          <Field label={t('recommendInput.pace')} hint={t('recommendInput.singleSelect')}>
            {/* 난이도는 관심사와 한 번에 온다. 하나를 다시 시도하면 둘 다 돌아온다 */}
            {metaError ? (
              <ListError message={errorDescription(t, metaError, 'recommendInput.paceError')} onRetry={retryMeta} />
            ) : (
              <div className="border-t border-line">
                {(meta?.difficulties ?? []).map((opt) => (
                  <button
                    key={opt.code}
                    type="button"
                    className="hg-option"
                    aria-pressed={difficulty === opt.code}
                    onClick={() => setDifficulty(opt.code as Difficulty)}
                  >
                    <b>{opt.label}</b>
                    {/* 설명은 enum 라벨이 아니라 UI 카피라 i18n에 남는다(types/course.ts 주석). */}
                    {DIFFICULTY_DESC_KEY[opt.code] ? <span>{t(DIFFICULTY_DESC_KEY[opt.code])}</span> : null}
                  </button>
                ))}
              </div>
            )}
          </Field>

          {missing.length > 0 && (
            <div role="status" className="mb-5 font-medium">
              {toReload.length > 0 && (
                <p>{t('recommendInput.reloadFirst', { items: toReload.map((item) => item.label).join(', ') })}</p>
              )}
              {toChoose.length > 0 && (
                <p>{t('recommendInput.missing', { items: toChoose.map((item) => item.label).join(', ') })}</p>
              )}
            </div>
          )}
          <Button disabled={missing.length > 0} onClick={handleSubmit}>
            {t('recommendInput.submit')}
            <ArrowRightIcon />
          </Button>
        </div>
      </div>
    </div>
  )
}

/** 섹션 하나. 제목 옆에 선택 방식을 알린다(프로토타입 S3). */
function Field({ label, hint, children }: { label: string; hint: string; children: ReactNode }) {
  return (
    <section className="border-line pb-10 not-first:border-t not-first:pt-9">
      <h2 className="mb-4.5 text-[22px]/[1.2] font-bold tracking-[-0.02em] text-accent-text">
        {label} <span className="text-[15px] font-normal tracking-normal text-text-soft">{hint}</span>
      </h2>
      {children}
    </section>
  )
}

/** 목록 하나를 받지 못했을 때. 나머지 입력은 그대로 쓸 수 있어 화면 전체를 오류로 바꾸지 않는다. */
function ListError({ message, onRetry }: { message: string; onRetry: () => void }) {
  const { t } = useTranslation()
  return (
    <div role="alert">
      <p className="mb-4">{message}</p>
      <Button outline onClick={onRetry}>
        {t('common.retry')}
      </Button>
    </div>
  )
}

export default RecommendInput
