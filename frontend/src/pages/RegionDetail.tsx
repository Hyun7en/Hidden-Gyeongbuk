import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import Container from '../components/Container'
import Card from '../components/Card'
import CardSkeleton from '../components/CardSkeleton'
import { Button, ButtonLink } from '../components/Button'
import { ArrowRightIcon } from '../components/Icons'
import Status from '../components/Status'
import { errorCode, fetchRegion, searchPlaces } from '../api/client'
import { errorDescription } from '../lib/errorDescription'
import { placeNames } from '../lib/placeNames'
import type { PlaceSummaryResponse, RegionDetailResponse } from '../api/types'
import { useLanguage } from '../context/LanguageContext'
import { useHubs } from '../hooks/useHubs'
import { useMetaOptions } from '../hooks/useMetaOptions'

const PREVIEW_SIZE = 6

/**
 * S2 지역 소개(ADR-019 신규).
 *
 * 소개와 미리보기를 한 페이지에 담고 전체 목록은 "더보기"로 S5에 넘긴다 — 지역 상세가
 * 장소 목록을 중복해서 갖지 않게 하기 위함이다(화면 설계서 S2).
 */
function RegionDetail() {
  const { t } = useTranslation()
  const { lang } = useLanguage()
  const { regionId } = useParams()
  const { hubs } = useHubs()
  const { labels } = useMetaOptions()
  const [region, setRegion] = useState<RegionDetailResponse | null>(null)
  const [places, setPlaces] = useState<PlaceSummaryResponse[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [photoFailed, setPhotoFailed] = useState(false)
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    if (!regionId) return
    let cancelled = false
    setRegion(null)
    setPlaces(null)
    setError(null)
    setPhotoFailed(false)
    fetchRegion(Number(regionId), lang)
      .then((r) => !cancelled && setRegion(r))
      .catch((e: unknown) => !cancelled && setError(errorCode(e)))
    searchPlaces({ regionId: Number(regionId), size: PREVIEW_SIZE }, lang)
      .then((res) => !cancelled && setPlaces(res.content))
      .catch(() => !cancelled && setPlaces([]))
    return () => {
      cancelled = true
    }
  }, [regionId, lang, attempt])

  if (error) {
    return (
      <Container className="py-16">
        <Status error title={t('region.error')} description={errorDescription(t, error)}>
          <Button onClick={() => setAttempt((n) => n + 1)}>{t('common.retry')}</Button>
        </Status>
      </Container>
    )
  }

  const hubName = hubs.find((h) => h.hubId === region?.hubId)?.name
  const { name, local } = placeNames(region?.name ?? null, region?.nameLocal ?? null)
  const photo = photoFailed ? undefined : region?.images[0]

  return (
    <div className="screen-in">
      <section className="hg-band">
        {/* 사진이 없는 지역은 자리도 두지 않는다 — 빈 칸이 첫 화면을 다 차지한다. */}
        {region === null ? (
          <div className="hg-sleeve hg-sleeve-wide hg-skeleton h-[clamp(300px,42vw,600px)]" />
        ) : photo ? (
          <div className="hg-sleeve hg-sleeve-wide h-[clamp(300px,42vw,600px)]">
            <img src={photo} alt="" className="h-full w-full object-cover" onError={() => setPhotoFailed(true)} />
          </div>
        ) : null}

        <Container className="flex flex-col gap-8 pt-11 pb-16 md:flex-row md:items-end md:gap-18 md:pb-18">
          <div className="min-w-0 md:flex-1">
            {hubName && <p className="font-medium">{t('region.hubBadge', { hub: hubName })}</p>}
            {local && (
              <p lang="ko" className="hg-local-region">
                {local}
              </p>
            )}
            <h1 className={`hg-page-title ${local ? 'mt-3.5' : 'mt-2.5'}`}>
              {region ? name : <span className="hg-skeleton inline-block w-48">&nbsp;</span>}
            </h1>
          </div>
          <div className="min-w-0 md:flex-1">
            {/* 소개 글 — 없으면 그 자리를 숨긴다(화면 설계서 S2 엣지 케이스) */}
            {region?.description && <p className="mb-7 text-lg/[1.6] text-pretty text-text">{region.description}</p>}
            {/* 이 지역이 미리 선택된 채로 추천 입력에 들어간다(ADR-019 결과 ④).
                파라미터 이름은 결과 화면(S4)과 같은 `regions`여야 한다 — 어긋나면 조용히 무시된다. */}
            <ButtonLink to={`/recommend?regions=${regionId}`}>
              {t('region.cta')}
              <ArrowRightIcon />
            </ButtonLink>
          </div>
        </Container>
      </section>

      {/* 대표 관광지 — 0개면 미리보기·더보기를 함께 숨긴다 */}
      {places === null || places.length > 0 ? (
        <Container className="pt-16 pb-16 md:pt-20 md:pb-26">
          <div className="flex flex-wrap items-center justify-between gap-5">
            <h2 className="hg-section-title">{t('region.highlights')}</h2>
            <ButtonLink to={`/places?regionId=${regionId}`} outline>
              {t('region.more')}
            </ButtonLink>
          </div>
          {/* 칸이 넓어 카드의 고정 높이로는 사진이 띠처럼 눌린다. 이 목록만 4:3으로 둔다. */}
          <div className="mt-9 grid grid-cols-2 gap-x-5 gap-y-11 md:grid-cols-3 [&_.hg-img]:aspect-[4/3] [&_.hg-img]:h-auto">
            {places === null
              ? Array.from({ length: PREVIEW_SIZE }).map((_, i) => <CardSkeleton key={i} />)
              : places.map((p) => (
                  <Card
                    key={p.placeId}
                    to={`/places/${p.placeId}`}
                    title={p.title}
                    titleLocal={p.titleLocal}
                    subtitle={[labels.placeType(p.placeType), region?.name].filter(Boolean).join(', ')}
                    imageUrl={p.firstImage}
                  />
                ))}
          </div>
        </Container>
      ) : null}
    </div>
  )
}

export default RegionDetail
