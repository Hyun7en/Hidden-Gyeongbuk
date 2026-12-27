import { useCallback, useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { errorCode, searchPlaces } from '../api/client'
import { useLanguage } from '../context/LanguageContext'
import { useRegions } from '../hooks/useRegions'
import { errorDescription } from '../lib/errorDescription'
import type { PlaceSummaryResponse } from '../api/types'
import Container from '../components/Container'
import { Button } from '../components/Button'
import Card from '../components/Card'
import CardSkeleton from '../components/CardSkeleton'
import Tag from '../components/Tag'
import SearchInput from '../components/SearchInput'
import { CloseIcon } from '../components/Icons'
import Status from '../components/Status'
import { type Interest } from '../types/course'
import { useMetaOptions } from '../hooks/useMetaOptions'

const PAGE_SIZE = 20

/**
 * S5 장소 목록/검색. 레이아웃은 프로토타입을 따른다 — 제목과 검색창이 한 줄, 그 아래 왼쪽에
 * 장소 종류, 오른쪽에 4열 목록. 1024px보다 좁으면 종류가 목록 위에 놓인다.
 *
 * <p><b>필터를 위가 아니라 옆에 두는 이유</b>: 분류가 9종이라 가로로 늘어놓으면 두 줄을
 * 차지하고, 그만큼 결과가 접힌다. 세로로 세우면 목록을 보면서 필터를 바꿀 수 있다.
 *
 * <p>필터축은 하나다 — 구 tag 축이 placeType과 같은 어휘로 합쳐졌다(ADR-024).
 * 다음 페이지는 자동이 아니라 <b>"더 보기" 버튼</b>으로 이어 붙인다. 이유는 버튼 자리의 주석에 있다.
 */
function PlaceExplore() {
  const { t } = useTranslation()
  const { lang } = useLanguage()
  const [searchParams, setSearchParams] = useSearchParams()
  const regionParam = searchParams.get('regionId')
  const regionId = regionParam ? Number(regionParam) : undefined
  const { regions } = useRegions()
  // 필터 칩 목록과 카드 배지 라벨의 단일 출처(API 명세서 §2.3).
  const { meta, labels } = useMetaOptions()

  const [activeType, setActiveType] = useState<Interest | null>(null)
  const [keyword, setKeyword] = useState('')
  const [places, setPlaces] = useState<PlaceSummaryResponse[] | null>(null)
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(0)
  const [loadingMore, setLoadingMore] = useState(false)
  const [loadMoreError, setLoadMoreError] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [attempt, setAttempt] = useState(0)

  // 조건이 바뀔 때마다 올라간다. 추가 요청은 보낼 때의 값과 다르면 이전 조건의 응답이므로 버린다.
  const queryVersion = useRef(0)

  const nameOf = (id?: number) => regions?.find((r) => r.regionId === id)?.name
  const regionName = nameOf(regionId)

  // 필터가 바뀌면 첫 페이지부터 다시 받는다. 디바운스는 키워드 때문에 필요하고,
  // cancelled 플래그가 없으면 늦게 도착한 이전 응답이 최신 결과를 덮어쓴다.
  useEffect(() => {
    let cancelled = false
    queryVersion.current += 1
    setError(null)
    setPlaces(null)
    setLoadingMore(false)
    setLoadMoreError(null)
    const handle = setTimeout(() => {
      searchPlaces(
        { regionId, placeType: activeType ?? undefined, keyword: keyword || undefined, page: 0, size: PAGE_SIZE },
        lang,
      )
        .then((res) => {
          if (cancelled) return
          setPlaces(res.content)
          setTotal(res.totalElements)
          setPage(0)
        })
        .catch((err: unknown) => {
          if (!cancelled) setError(errorCode(err))
        })
    }, 250)
    return () => {
      cancelled = true
      clearTimeout(handle)
    }
  }, [regionId, activeType, keyword, lang, attempt])

  const hasMore = places !== null && places.length < total

  const loadMore = useCallback(() => {
    if (!hasMore || loadingMore) return
    setLoadingMore(true)
    setLoadMoreError(null)
    const version = queryVersion.current
    const next = page + 1
    searchPlaces(
      { regionId, placeType: activeType ?? undefined, keyword: keyword || undefined, page: next, size: PAGE_SIZE },
      lang,
    )
      .then((res) => {
        if (version !== queryVersion.current) return
        setPlaces((prev) => [...(prev ?? []), ...res.content])
        setPage(next)
      })
      .catch((err: unknown) => {
        if (version === queryVersion.current) setLoadMoreError(errorCode(err))
      })
      .finally(() => {
        if (version === queryVersion.current) setLoadingMore(false)
      })
  }, [hasMore, loadingMore, page, regionId, activeType, keyword, lang])

  function clearRegion() {
    const next = new URLSearchParams(searchParams)
    next.delete('regionId')
    setSearchParams(next)
  }

  /** 검색어와 종류를 지운다. 지역은 위의 칩으로 따로 해제한다. */
  function clearSearch() {
    setKeyword('')
    setActiveType(null)
  }

  return (
    <Container className="screen-in pt-7 pb-24">
      <div className="flex flex-wrap items-end justify-between gap-7">
        <h1 className="hg-page-title">
          {regionName ? t('placeExplore.inRegion', { region: regionName }) : t('placeExplore.title')}
        </h1>
        <SearchInput
          value={keyword}
          onChange={setKeyword}
          placeholder={t('placeExplore.searchPlaceholder') ?? undefined}
          className="md:max-w-[420px]"
        />
      </div>

      {/* 지역 경유로 들어왔으면 해제할 수 있게 한다. 어느 지역인지는 제목에 있다 */}
      {regionId !== undefined && (
        <button
          type="button"
          onClick={clearRegion}
          className="hg-tag mt-6 border-accent font-semibold text-accent-text"
        >
          {t('placeExplore.clearRegion')}
          <CloseIcon />
        </button>
      )}

      <div className="mt-10 flex flex-col items-start gap-10 lg:mt-13 lg:flex-row lg:gap-12">
        {/*
          데스크톱에서 스크롤을 따라온다. 목록이 길어지면 필터가 위로 사라져 분류를 바꾸려면
          맨 위까지 올라가야 했다. 부모가 items-start라 aside가 늘어나지 않아 sticky가 먹는다.
          좁은 화면은 필터가 목록 위에 가로로 놓여 있어 붙이면 화면만 잡아먹으므로 lg부터만 건다.
        */}
        <aside className="w-full flex-none lg:sticky lg:top-6 lg:w-[200px]">
          <h2 className="mb-4 text-lg font-bold text-accent-text">{t('placeExplore.placeType')}</h2>
          <div className="flex flex-wrap items-start gap-2.5 lg:flex-col">
            <Tag active={activeType === null} onClick={() => setActiveType(null)}>
              {t('placeExplore.all')}
            </Tag>
            {(meta?.placeTypes ?? []).map((opt) => (
              <Tag
                key={opt.code}
                active={activeType === opt.code}
                onClick={() => setActiveType(opt.code as Interest)}
              >
                {opt.label}
              </Tag>
            ))}
          </div>
        </aside>

        <div className="w-full min-w-0 flex-1">
          {error ? (
            <Status error title={t('placeExplore.error')} description={errorDescription(t, error, 'placeExplore.errorDesc')}>
              <Button onClick={() => setAttempt((n) => n + 1)}>{t('common.retry')}</Button>
            </Status>
          ) : places === null ? (
            <div className={GRID}>
              {Array.from({ length: 8 }).map((_, i) => (
                <CardSkeleton key={i} />
              ))}
            </div>
          ) : places.length === 0 ? (
            <Status
              title={t('placeExplore.empty')}
              description={t(regionId === undefined ? 'placeExplore.emptyDesc' : 'placeExplore.emptyInRegionDesc')}
            >
              <Button outline onClick={clearSearch}>
                {t('placeExplore.clearSearch')}
              </Button>
            </Status>
          ) : (
            <>
              <div className={GRID}>
                {places.map((place) => (
                  <Card
                    key={place.placeId}
                    to={`/places/${place.placeId}`}
                    title={place.title}
                    titleLocal={place.titleLocal}
                    subtitle={[labels.placeType(place.placeType), nameOf(place.regionId)].filter(Boolean).join(', ')}
                    imageUrl={place.firstImage}
                  />
                ))}
                {/* 다음 페이지를 기다리는 동안 그리드 안에 자리를 채운다 — 목록이 튀지 않는다 */}
                {loadingMore ? Array.from({ length: 4 }).map((_, i) => <CardSkeleton key={`more-${i}`} />) : null}
              </div>
              {/*
                자동 로드가 아니라 버튼이다. 무한 스크롤이면 1,305건 기준 66페이지를 훑어야
                푸터에 닿는데, 거기에 이용약관·개인정보처리방침 링크가 있어 사실상 도달
                불가였다. 버튼이면 목록이 이어지는 느낌은 유지하면서 푸터가 항상 바로 아래다.
              */}
              {hasMore ? (
                <div className="mt-16 flex flex-wrap items-center gap-5">
                  <Button outline onClick={loadMore} disabled={loadingMore}>
                    {loadingMore ? t('common.loading') : t('placeExplore.loadMore')}
                  </Button>
                  {/* 남은 규모를 숫자로 보여준다 — 페이지네이션을 안 쓰면서 잃는 유일한 정보다 */}
                  <p className="text-text-soft">
                    {t('placeExplore.shownCount', { shown: places.length, count: total })}
                  </p>
                  {loadMoreError ? (
                    <p role="alert" className="w-full">
                      {errorDescription(t, loadMoreError, 'placeExplore.loadMoreError')}
                    </p>
                  ) : null}
                </div>
              ) : (
                <p className="mt-16 text-text-soft">{t('placeExplore.endReached')}</p>
              )}
            </>
          )}
        </div>
      </div>
    </Container>
  )
}

/** 목록의 칸. 칸 폭이 화면마다 달라 사진은 고정 높이 대신 정사각형으로 둔다. */
const GRID =
  'grid grid-cols-2 gap-x-5 gap-y-10 md:grid-cols-4 [&_.hg-img]:aspect-square [&_.hg-img]:h-auto'

export default PlaceExplore
