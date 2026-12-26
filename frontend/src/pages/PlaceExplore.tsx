import { useCallback, useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { searchPlaces } from '../api/client'
import { useLanguage } from '../context/LanguageContext'
import { useRegions } from '../hooks/useRegions'
import type { PlaceSummaryResponse } from '../api/types'
import Container from '../components/Container'
import Card from '../components/Card'
import CardSkeleton from '../components/CardSkeleton'
import Tag from '../components/Tag'
import SearchInput from '../components/SearchInput'
import { type Interest } from '../types/course'
import { useMetaOptions } from '../hooks/useMetaOptions'

const PAGE_SIZE = 20

/**
 * S5 장소 목록/검색. 레이아웃은 프로토타입을 따른다 — 제목과 검색창이 한 줄, 그 아래 좌측
 * 220px 필터 사이드바 + 우측 4열 그리드.
 *
 * <p><b>필터를 위가 아니라 옆에 두는 이유</b>: 분류가 9종이라 가로로 늘어놓으면 두 줄을
 * 차지하고, 그만큼 결과가 접힌다. 세로로 세우면 목록을 보면서 필터를 바꿀 수 있다.
 *
 * <p>필터축은 하나다 — 구 tag 축이 placeType과 같은 어휘로 합쳐졌다(ADR-024).
 * 페이징은 버튼이 아니라 <b>무한 스크롤</b>이다(Wireframe S5).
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
  const [loadMoreFailed, setLoadMoreFailed] = useState(false)
  const [error, setError] = useState<string | null>(null)

  // 조건이 바뀔 때마다 올라간다. 추가 요청은 보낼 때의 값과 다르면 이전 조건의 응답이므로 버린다.
  const queryVersion = useRef(0)

  const regionName = regions?.find((r) => r.regionId === regionId)?.name

  // 필터가 바뀌면 첫 페이지부터 다시 받는다. 디바운스는 키워드 때문에 필요하고,
  // cancelled 플래그가 없으면 늦게 도착한 이전 응답이 최신 결과를 덮어쓴다.
  useEffect(() => {
    let cancelled = false
    queryVersion.current += 1
    setError(null)
    setPlaces(null)
    setLoadingMore(false)
    setLoadMoreFailed(false)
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
        .catch((err: Error) => {
          if (!cancelled) setError(err.message)
        })
    }, 250)
    return () => {
      cancelled = true
      clearTimeout(handle)
    }
  }, [regionId, activeType, keyword, lang])

  const hasMore = places !== null && places.length < total

  const loadMore = useCallback(() => {
    if (!hasMore || loadingMore) return
    setLoadingMore(true)
    setLoadMoreFailed(false)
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
      .catch(() => {
        if (version === queryVersion.current) setLoadMoreFailed(true)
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

  return (
    <Container className="screen-in py-6 pb-14">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <h1 className="font-[family-name:var(--font-serif-heading)] text-2xl font-semibold">
          {regionName ? t('placeExplore.inRegion', { region: regionName }) : t('placeExplore.title')}
        </h1>
        <SearchInput
          value={keyword}
          onChange={setKeyword}
          placeholder={t('placeExplore.searchPlaceholder') ?? undefined}
          size="md"
          className="w-full md:w-[280px]"
        />
      </div>

      {/* 지역 경유로 들어왔으면 그 지역을 보여주고 해제할 수 있게 한다 */}
      {regionId !== undefined && (
        <button
          type="button"
          onClick={clearRegion}
          className="mt-3 border border-line px-2.5 py-1 text-xs text-text-soft transition-colors hover:border-accent-hover hover:text-accent-text"
        >
          {t('placeExplore.clearRegion')} ×
        </button>
      )}

      <div className="mt-4 flex flex-col items-start gap-5 md:flex-row md:gap-8">
        {/*
          데스크톱에서 스크롤을 따라온다. 목록이 길어지면 필터가 위로 사라져 분류를 바꾸려면
          맨 위까지 올라가야 했다. 부모가 items-start라 aside가 늘어나지 않아 sticky가 먹는다.
          모바일은 필터가 목록 위에 가로로 놓여 있어 붙이면 화면만 잡아먹으므로 md부터만 건다.
        */}
        <aside className="w-full flex-none md:sticky md:top-4 md:w-[220px]">
          <p className="mb-2.5 text-[13px] font-semibold">{t('placeExplore.placeType')}</p>
          <div className="flex flex-wrap items-start gap-2 md:flex-col">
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

        <div className="min-w-0 flex-1">
          {error ? (
            <p className="text-sm text-text-soft">{t('placeExplore.error', { error })}</p>
          ) : places === null ? (
            <div className="grid grid-cols-2 gap-4 md:grid-cols-4 md:gap-5">
              {Array.from({ length: 8 }).map((_, i) => (
                <CardSkeleton key={i} />
              ))}
            </div>
          ) : places.length === 0 ? (
            <p className="py-16 text-center text-sm text-text-soft">{t('placeExplore.empty')}</p>
          ) : (
            <>
              <div className="grid grid-cols-2 gap-4 md:grid-cols-4 md:gap-5">
                {places.map((place) => (
                  <Card
                    key={place.placeId}
                    to={`/places/${place.placeId}`}
                    title={place.title ?? ''}
                    subtitle={place.addr}
                    badge={labels.placeType(place.placeType)}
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
                <div className="mt-8 flex flex-col items-center gap-2">
                  {loadMoreFailed ? (
                    <p role="alert" className="text-sm text-text-soft">
                      {t('placeExplore.loadMoreError')}
                    </p>
                  ) : null}
                  <button
                    type="button"
                    onClick={loadMore}
                    disabled={loadingMore}
                    className="border border-line px-5 py-2 text-sm text-text transition-colors hover:border-accent-hover hover:text-accent-text disabled:opacity-50"
                  >
                    {loadingMore ? t('common.loading') : t('placeExplore.loadMore')}
                  </button>
                  {/* 남은 규모를 숫자로 보여준다 — 페이지네이션을 안 쓰면서 잃는 유일한 정보다 */}
                  <p className="text-xs text-text-soft">
                    {t('placeExplore.shownCount', { shown: places.length, count: total })}
                  </p>
                </div>
              ) : (
                <p className="mt-8 text-center text-xs text-text-soft">{t('placeExplore.endReached')}</p>
              )}
            </>
          )}
        </div>
      </div>
    </Container>
  )
}

export default PlaceExplore
