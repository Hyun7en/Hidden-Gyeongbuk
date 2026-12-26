import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { ApiRequestError, recommendCourses } from '../api/client'
import type { CourseConstraints, CourseResponse } from '../api/types'
import Container from '../components/Container'
import CourseItinerary from '../components/CourseItinerary'
import { Button, ButtonLink } from '../components/Button'
import { ArrowRightIcon } from '../components/Icons'
import Status from '../components/Status'
import { useHubs } from '../hooks/useHubs'
import { useLanguage } from '../context/LanguageContext'
import { formatDateRange, isPastTrip, tripLengthLabel } from '../lib/tripDates'
import { type Difficulty, type Interest } from '../types/course'

/**
 * S4 추천 결과. 결과 목록과 코스 상세가 <b>한 화면</b>이다(화면 설계서 S4) — 모바일은 아코디언,
 * 데스크톱은 좌측 목록(420px) + 우측 상세 분할이다. 코스를 비교하려면 목록과 내용을 오가야 하는데,
 * 화면을 나누면 그 왕복이 매번 페이지 전환이 된다.
 *
 * <p>URL이 화면의 정본이다. 추천 조건이 전부 쿼리에 있어 이 주소만으로 재계산되고(무상태,
 * ADR-003/009), `/recommend/results/:rank`로 특정 코스를 펼친 상태까지 공유된다.
 */
function RecommendResults() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const { rank: rankParam } = useParams()
  const { hubs } = useHubs()
  const { lang } = useLanguage()

  const hubId = Number(searchParams.get('hub'))
  const startDate = searchParams.get('startDate')
  const endDate = searchParams.get('endDate')
  const difficulty = (searchParams.get('difficulty') as Difficulty) ?? 'NORMAL'
  const interestsParam = searchParams.get('interests')
  const regionsParam = searchParams.get('regions')

  const interests = useMemo(
    () => (interestsParam?.split(',').filter(Boolean) ?? []) as Interest[],
    [interestsParam],
  )
  const regionIds = useMemo(
    () => regionsParam?.split(',').map(Number).filter((n) => !Number.isNaN(n)) ?? [],
    [regionsParam],
  )

  const [courses, setCourses] = useState<CourseResponse[] | null>(null)
  const [constraints, setConstraints] = useState<CourseConstraints | null>(null)
  const [noFestival, setNoFestival] = useState(false)
  const [error, setError] = useState<{ code: string; message: string } | null>(null)
  const [openRank, setOpenRank] = useState<number | null>(rankParam ? Number(rankParam) : null)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    if (!hubId || !startDate || !endDate) return
    let cancelled = false
    setCourses(null)
    setConstraints(null)
    setNoFestival(false)
    setError(null)
    recommendCourses({ hubId, regionIds, startDate, endDate, difficulty, interests }, lang)
      .then((res) => {
        if (cancelled) return
        setCourses(res.courses)
        setConstraints(res.constraints)
        setNoFestival(!res.festivalDuringTrip)
        // 아무것도 안 펼쳐진 상태로 두면 데스크톱 우측이 빈 채로 남는다 — 1위를 기본으로 연다.
        setOpenRank((prev) => prev ?? res.courses[0]?.rank ?? null)
      })
      .catch((err: Error) => {
        if (cancelled) return
        setError({ code: err instanceof ApiRequestError ? err.code : 'INTERNAL_ERROR', message: err.message })
      })
    return () => {
      cancelled = true
    }
  }, [hubId, startDate, endDate, difficulty, interests, regionIds, lang, attempt])

  const matchedHub = hubs.find((h) => h.hubId === hubId)
  const tripLabel = startDate && endDate ? tripLengthLabel(t, startDate, endDate) : ''

  function selectCourse(rank: number, collapsible: boolean) {
    const next = collapsible && openRank === rank ? null : rank
    setOpenRank(next)
    // 펼친 코스를 주소에 남겨 공유·새로고침이 같은 상태로 돌아오게 한다. 조건 쿼리는 유지한다.
    const pathname = next === null ? '/recommend/results' : `/recommend/results/${next}`
    navigate({ pathname, search: `?${searchParams}` }, { replace: true })
  }

  if (!hubId || !startDate || !endDate) {
    return (
      <Shell>
        <Status title={t('recommendResults.missingParams')} description={t('recommendResults.missingParamsDesc')}>
          <ButtonLink to="/recommend">
            {t('recommendInput.title')}
            <ArrowRightIcon />
          </ButtonLink>
        </Status>
      </Shell>
    )
  }

  const openCourse = courses?.find((c) => c.rank === openRank) ?? null
  const hasNotice = isPastTrip(startDate) || noFestival

  return (
    <Shell
      conditions={
        // 적용된 조건·제약을 한 줄로 — 결과가 왜 이렇게 나왔는지의 근거다.
        <p className="mt-5 flex flex-wrap gap-x-7 gap-y-1 font-medium">
          <span>{matchedHub?.name ?? `Hub ${hubId}`}</span>
          <span>{formatDateRange(lang, startDate, endDate)}</span>
          <span>{tripLabel}</span>
          {constraints ? (
            <>
              <span>{t('recommendResults.constraintPlaces', { count: constraints.placeCount })}</span>
              <span>{t('recommendResults.constraintDistance', { km: constraints.maxDistanceKm })}</span>
            </>
          ) : null}
        </p>
      }
    >
      {/* 과거 날짜 링크는 막지 않고 알리기만 한다(ADR-020 결과 ④) — 오래된 공유 링크로 들어온 경우다. */}
      {hasNotice ? (
        <div className="mb-10 flex flex-col gap-3">
          {isPastTrip(startDate) ? <p className="hg-notice">{t('recommendResults.pastTrip')}</p> : null}
          {noFestival ? <p className="hg-notice">{t('recommendResults.noFestival')}</p> : null}
        </div>
      ) : null}

      {error ? (
        <ErrorPanel code={error.code} search={`?${searchParams}`} onRetry={() => setAttempt((n) => n + 1)} />
      ) : courses === null ? (
        <Loading />
      ) : courses.length === 0 ? (
        <EmptyPanel search={`?${searchParams}`} />
      ) : (
        <>
          {/* 데스크톱: 좌 목록 420px + 우 상세 */}
          <div className="hidden items-start gap-12 md:flex">
            <div className={LIST_COLUMN}>
              {courses.map((course) => (
                <button
                  key={course.rank}
                  type="button"
                  className="hg-course"
                  aria-pressed={course.rank === openRank}
                  onClick={() => selectCourse(course.rank, false)}
                >
                  <CourseFacts course={course} />
                </button>
              ))}
            </div>
            <div className="min-w-0 flex-1">
              {openCourse ? (
                <CourseItinerary course={openCourse} hub={matchedHub} title={routeLabel(openCourse)} />
              ) : (
                <p className="text-text-soft">{t('recommendResults.pickOne')}</p>
              )}
            </div>
          </div>

          {/* 모바일: 아코디언. 항목과 지도는 화면 양끝까지 닿고, 위에 안내가 없으면 띠에도 붙는다. */}
          <div className={`-mx-6 md:hidden ${hasNotice ? '' : '-mt-10'}`}>
            {courses.map((course) => {
              const open = course.rank === openRank
              return (
                <div key={course.rank}>
                  <button
                    type="button"
                    className="hg-course"
                    aria-expanded={open}
                    onClick={() => selectCourse(course.rank, true)}
                  >
                    <CourseFacts course={course} />
                  </button>
                  {open ? <CourseItinerary course={course} hub={matchedHub} title={routeLabel(course)} compact /> : null}
                </div>
              )
            })}
          </div>
        </>
      )}
    </Shell>
  )
}

/** 코스 목록의 폭. 좁은 PC 화면에서는 일정에 자리를 내준다. */
const LIST_COLUMN = 'flex w-[clamp(260px,34%,420px)] flex-none flex-col'

/** 고르기 전에 비교하는 정보. 가장 먼저 보는 이동 거리를 크게 쓴다. */
function CourseFacts({ course }: { course: CourseResponse }) {
  const { t } = useTranslation()
  const places = course.days.reduce((sum, d) => sum + d.places.length, 0)
  return (
    <>
      <span className="min-w-0">
        <b>{routeLabel(course)}</b>
        <small>
          {t('recommendResults.coursePlaces', { count: places })},{' '}
          {t('recommendResults.courseCounties', { count: course.regionCount })}
        </small>
      </span>
      <span className="hg-km">
        {course.totalDistanceKm.toFixed(1)}
        <i> km</i>
      </span>
    </>
  )
}

/** 실제 배치와 같은 모양의 빈 칸. 코스가 도착해도 화면이 튀지 않는다. */
function Loading() {
  const { t } = useTranslation()
  return (
    <div aria-busy="true">
      <div role="status">
        <h2 className="text-[30px]/[1.2] font-bold tracking-[-0.03em] text-accent-text">
          {t('recommendResults.searching')}
        </h2>
        <p className="mt-2.5 text-text-soft">{t('recommendResults.searchingSub')}</p>
      </div>
      <div className="mt-9 flex flex-col items-start gap-x-12 gap-y-3 md:flex-row" aria-hidden="true">
        <div className={`${LIST_COLUMN} gap-3 max-md:w-full`}>
          {[1, 2, 3].map((i) => (
            <div key={i} className="hg-skeleton h-[120px]" />
          ))}
        </div>
        <div className="w-full min-w-0 flex-1 max-md:hidden">
          <div className="hg-sleeve hg-sleeve-map hg-skeleton h-[400px]" />
          <div className="hg-skeleton mt-8 mb-9 h-[34px] w-3/5" />
          <div className="hg-days">
            {[1, 2].map((day) => (
              <div key={day} className="hg-day">
                <div className="hg-skeleton mb-5 h-[22px] w-[30%]" />
                {[1, 2, 3, 4].map((i) => (
                  <div key={i} className="hg-skeleton mb-6.5 h-4 w-4/5" />
                ))}
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  )
}

/**
 * 422와 빈 결과는 <b>고장이 아니다</b> — 조건이 좁아 코스를 못 만든 것이라 재시도 버튼을 주면
 * 안 된다(화면 설계서 C3: 에러/빈 상태/정상 흐름 구분). 할 일은 조건을 넓히는 것이다.
 */
function EmptyPanel({ search }: { search: string }) {
  const { t } = useTranslation()
  return (
    <Status title={t('recommendResults.emptyTitle')} description={t('recommendResults.emptyDesc')}>
      <ButtonLink to={`/recommend${search}`}>{t('recommendResults.resetConditions')}</ButtonLink>
    </Status>
  )
}

function ErrorPanel({ code, search, onRetry }: { code: string; search: string; onRetry: () => void }) {
  const { t } = useTranslation()
  if (code === 'NO_COURSE_FOUND') {
    return <EmptyPanel search={search} />
  }
  return (
    <Status error title={t('recommendResults.error')} description={t('recommendResults.errorDesc')}>
      <Button onClick={onRetry}>{t('recommendResults.retry')}</Button>
      <ButtonLink to={`/recommend${search}`} outline>
        {t('recommendResults.resetConditions')}
      </ButtonLink>
    </Status>
  )
}

/** 코스를 알아보게 하는 이름 — 앞쪽 장소 셋을 잇는다. */
function routeLabel(course: CourseResponse): string {
  return course.days
    .flatMap((d) => d.places)
    .map((p) => (p.title ?? '').split(' ')[0])
    .filter((v, i, arr) => v !== '' && arr.indexOf(v) === i)
    .slice(0, 3)
    .join(' · ')
}

/** 색면 위의 제목과 조건, 그 아래 본문. */
function Shell({ conditions, children }: { conditions?: React.ReactNode; children: React.ReactNode }) {
  const { t } = useTranslation()
  return (
    <div className="screen-in">
      <section className="hg-band">
        <Container className="pt-7 pb-11">
          <h1 className="hg-page-title">{t('recommendResults.title')}</h1>
          {conditions}
        </Container>
      </section>
      <Container className="pt-10 pb-24">{children}</Container>
    </div>
  )
}

export default RecommendResults
