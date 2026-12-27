import { useEffect, useRef, useState } from 'react'
import { useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { errorCode, fetchNearby, fetchPlaceDetail } from '../api/client'
import { googleDirectionsUrl, kakaoDirectionsUrl } from '../lib/directions'
import { errorDescription } from '../lib/errorDescription'
import { placeNames } from '../lib/placeNames'
import { formatDateRange } from '../lib/tripDates'
import { useLanguage } from '../context/LanguageContext'
import type { PlaceDetailResponse, PlaceNearbyResponse } from '../api/types'
import Container from '../components/Container'
import { Button, ButtonLink } from '../components/Button'
import Card from '../components/Card'
import { ArrowLeftIcon, ArrowRightIcon } from '../components/Icons'
import KakaoMap from '../components/KakaoMap'
import ShareButton from '../components/ShareButton'
import Status from '../components/Status'
import { useMetaOptions } from '../hooks/useMetaOptions'
import { useRegions } from '../hooks/useRegions'

/**
 * S6 장소 상세.
 *
 * 위는 큰 사진과 색면이다. 색면에는 이동에 필요한 것(이름, 주소, 지도 버튼, 전화번호)을 모은다.
 * 아래는 설명과 지도, 주변 장소다. 1024px보다 좁으면 모두 한 줄로 쌓인다.
 *
 * <b>설명은 접지 않는다</b>. P3에게 `overview`가 핵심 콘텐츠이고, 더보기로 감추면 가치가
 * 사라진다(User Persona §4-5).
 */
function PlaceDetail() {
  const { t } = useTranslation()
  const { lang } = useLanguage()
  const { placeId } = useParams()
  // 분류 배지 라벨은 백엔드가 요청 언어로 해석해 준다(API 명세서 §2.3).
  const { labels } = useMetaOptions()
  const { regions } = useRegions()
  const [place, setPlace] = useState<PlaceDetailResponse | null>(null)
  const [nearby, setNearby] = useState<PlaceNearbyResponse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [photo, setPhoto] = useState(0)
  // 원본 CDN이 사진을 내리면 URL은 남고 로딩만 실패한다. 그런 사진은 목록에서 뺀다.
  const [failedPhotos, setFailedPhotos] = useState<string[]>([])
  const [copyResult, setCopyResult] = useState<'copied' | 'copyFailed' | null>(null)
  const [attempt, setAttempt] = useState(0)
  const touchX = useRef<number | null>(null)

  useEffect(() => {
    if (!placeId) return
    let cancelled = false
    setPlace(null)
    setNearby([])
    setError(null)
    setPhoto(0)
    setFailedPhotos([])
    setCopyResult(null)
    fetchPlaceDetail(Number(placeId), lang)
      .then((p) => {
        if (cancelled) return
        setPlace(p)
        if (p.lat != null && p.lng != null) {
          fetchNearby({ lat: p.lat, lng: p.lng }, lang)
            .then((n) => !cancelled && setNearby(n.filter((x) => x.place.placeId !== p.placeId)))
            .catch(() => undefined)
        }
      })
      .catch((err: unknown) => !cancelled && setError(errorCode(err)))
    return () => {
      cancelled = true
    }
  }, [placeId, lang, attempt])

  if (error) {
    return (
      <Container className="py-16">
        <Status error title={t('placeDetail.error')} description={errorDescription(t, error, 'placeDetail.errorDesc')}>
          <Button onClick={() => setAttempt((n) => n + 1)}>{t('common.retry')}</Button>
        </Status>
      </Container>
    )
  }

  if (!place) {
    return (
      <div className="screen-in @container">
        <section className="hg-band flex flex-col lg:flex-row">
          <div className={`${PHOTO} hg-skeleton`} />
          <div className={PANEL}>
            <div className="flex flex-col gap-4">
              <div className="hg-skeleton h-12 w-4/5" />
              <div className="hg-skeleton h-5 w-2/5" />
            </div>
            <div className="hg-skeleton h-40" />
          </div>
        </section>
      </div>
    )
  }

  /*
   * 대표 사진을 앞세우고 추가 사진을 뒤에 붙인다(중복 제거).
   *
   * 예전엔 `images`가 있으면 `firstImage`를 통째로 무시했다. 그런데 목록·카드에 걸리는 것은
   * `firstImage`이고 갤러리는 detailImage2가 준 `images`라, **두 목록이 다르면 카드에서 본
   * 사진이 상세에 아예 없다.** detailImage2가 대표 사진을 포함해 주는지는 확인하지 않았으므로
   * (외부 API 연동 설계서 §9.5) 어느 쪽이든 어긋나지 않게 합쳐 둔다.
   *
   * 중복 제거는 URL 문자열 기준이다. 같은 사진이 다른 경로로 오면 못 거르지만, 그건 두 장이
   * 나란히 보이는 정도라 대표 사진이 사라지는 것보다 훨씬 가볍다.
   */
  const photos = [...new Set([place.firstImage, ...place.images])].filter(
    (url): url is string => !!url && !failedPhotos.includes(url),
  )
  // 마지막 사진이 실패해 빠지면 번호가 목록을 벗어난다.
  const index = Math.min(photo, photos.length - 1)
  const showArrows = photos.length > 1
  const movePhoto = (step: 1 | -1) => setPhoto((index + step + photos.length) % photos.length)

  const regionName = regions?.find((r) => r.regionId === place.regionId)?.name
  const { name, local } = placeNames(place.title, place.titleLocal)
  const markers =
    place.lat != null && place.lng != null ? [{ lat: place.lat, lng: place.lng, label: place.title ?? '' }] : []

  /**
   * 주소 복사. 국문 주소를 우선한다 — 택시 기사·현지인에게 보여주는 용도라 번역된 주소로는
   * 실제 이동이 안 된다(User Persona §4-1). 국문이 없으면 표시 중인 주소라도 복사한다.
   */
  async function copyLocalAddress() {
    const target = place?.addrLocal ?? place?.addr
    if (!target) return
    try {
      await navigator.clipboard.writeText(target)
      setCopyResult('copied')
      setTimeout(() => setCopyResult((result) => (result === 'copied' ? null : result)), 2000)
    } catch {
      // 권한을 막아 둔 브라우저나 앱 안의 브라우저에서 실패한다. 직접 복사할 동안 안내를 지우지 않는다.
      setCopyResult('copyFailed')
    }
  }

  return (
    <div className="screen-in @container">
      <section className="hg-band flex flex-col lg:flex-row">
        {/* 사진 넘기기 — 버튼은 항상 있고, 휴대폰에서는 밀어서도 넘긴다 */}
        <div
          className={`${PHOTO} touch-pan-y`}
          onTouchStart={(e) => (touchX.current = e.touches[0]?.clientX ?? null)}
          onTouchEnd={(e) => {
            const start = touchX.current
            const end = e.changedTouches[0]?.clientX
            if (start == null || end == null || !showArrows) return
            if (Math.abs(end - start) < 40) return
            movePhoto(end < start ? 1 : -1)
          }}
        >
          {photos.length > 0 ? (
            <img
              src={photos[index]}
              alt={place.title ?? ''}
              className="absolute inset-0 h-full w-full object-cover"
              onError={() => setFailedPhotos((urls) => [...urls, photos[index]])}
            />
          ) : (
            <p className="absolute inset-0 flex items-center justify-center text-lg text-text">
              {t('placeDetail.noPhoto')}
            </p>
          )}

          {showArrows && (
            <div className="hg-photo-nav absolute bottom-6 left-6">
              <button
                type="button"
                className="hg-icon-btn"
                aria-label={t('common.a11yPrevPhoto')}
                onClick={() => movePhoto(-1)}
              >
                <ArrowLeftIcon />
              </button>
              <span>
                {index + 1} / {photos.length}
              </span>
              <button
                type="button"
                className="hg-icon-btn"
                aria-label={t('common.a11yNextPhoto')}
                onClick={() => movePhoto(1)}
              >
                <ArrowRightIcon />
              </button>
            </div>
          )}
        </div>

        <div className={PANEL}>
          <div>
            {/* 간판과 맞춰 보는 이름이라 한글을 크게 둔다. 없으면 이름만 크게 둔다 */}
            {local ? (
              <>
                <p lang="ko" className="hg-page-title leading-[1.05] tracking-[-0.06em]">
                  {local}
                </p>
                <h1 className="mt-4.5 text-[30px]/[1.15] font-bold tracking-[-0.03em] wrap-anywhere">{name}</h1>
              </>
            ) : (
              <h1 className="hg-section-title leading-[1.1]">{name}</h1>
            )}
            {/* 분류는 하나다 — 장소당 place_type이 정확히 하나이고 별도 태그 축은 없다(ADR-024) */}
            <p className="mt-3">
              {[labels.placeType(place.placeType), regionName].filter(Boolean).join(', ')}
            </p>
            {place.festival && (
              <>
                <p className="mt-7 text-sm">{t('placeDetail.festival')}</p>
                <p className="mt-0.5 text-[22px] font-bold tracking-[-0.02em]">
                  {formatDateRange(lang, place.festival.startDate, place.festival.endDate)}
                </p>
              </>
            )}
          </div>

          <div>
            {place.addr && <p>{place.addr}</p>}
            {/*
              현지 표기 주소는 요청 언어 주소와 다를 때만 따로 보여준다 — 국문 요청이면 둘이 같다.
            */}
            {place.addrLocal && place.addrLocal !== place.addr && (
              <>
                <p className="mt-4.5 text-sm">{t('placeDetail.localAddress')}</p>
                <p className="mt-0.5 text-[19px]/[1.4] font-bold" lang="ko">
                  {place.addrLocal}
                </p>
              </>
            )}
            {/*
              연락처(화면 설계서 S6 ③). whitespace-pre-line인 이유 — 소스가 연락처를 여러 개 줄 때
              <br>로 끊어 보내고 백엔드가 그 자리를 줄바꿈으로 남긴다(StagingValues.displayableTel).
              실측 예: 1330 관광통역안내 + 축제사무국 번호가 한 칸에 들어온다. 한 줄로 이으면 100자가
              넘어 읽을 수 없다.
            */}
            {place.tel && <p className="mt-3.5 whitespace-pre-line">{place.tel}</p>}
            <div className="mt-5 flex flex-wrap items-center gap-2.5">
              {place.lat != null && place.lng != null && (
                // 지도 앱은 둘 다 둔다 — 국내는 카카오가 정확하고, 해외 이용자는 구글만 쓰는 경우가 많다.
                <>
                  <ButtonLink to={kakaoDirectionsUrl(place.title ?? '', place.lat, place.lng)} external>
                    Kakao Map
                  </ButtonLink>
                  <ButtonLink to={googleDirectionsUrl(place.lat, place.lng)} external>
                    Google Maps
                  </ButtonLink>
                </>
              )}
              {/*
                복사 버튼은 주소가 있으면 <b>항상</b> 낸다 — 주소를 복사해 택시 기사에게 보여주는
                것이 이 화면의 핵심 동작이다(User Persona §4-1). 복사되는 값은 국문 주소를 우선한다.
              */}
              {(place.addrLocal || place.addr) && (
                <Button outline onClick={copyLocalAddress}>
                  {t('placeDetail.copy')}
                </Button>
              )}
            </div>
            {/* 한 줄은 아래 여백에 들어가 화면이 밀리지 않는다. 좁은 화면에서 두 줄이 되면 색면이 늘어난다 */}
            {copyResult && (
              <p role="status" className="-mb-[calc(1lh+8px)] pt-2">
                {t(`placeDetail.${copyResult}`)}
              </p>
            )}
          </div>
        </div>
      </section>

      <Container className="pt-14 pb-24 lg:pt-18">
        {/*
          요청 언어 행이 없어 다른 언어로 폴백된 경우를 밝힌다(API 명세서 §1.1이 resolvedLang을
          내려주는 이유가 이것이다).

          <b>기계 번역 표시로는 이 경우가 안 잡힌다.</b> 폴백된 행의 source는 그 행 기준이라
          보통 OFFICIAL이고, 그러면 아래 조건에 안 걸려 영문 사용자가 한국어를 보면서 아무
          설명도 못 받는다. 제목까지 폴백되므로 overview 유무와 무관하게 띄운다.
        */}
        {place.resolvedLang && place.resolvedLang !== lang && (
          <p className="hg-notice mb-10">{t('placeDetail.languageFallback')}</p>
        )}

        <div className="flex flex-col gap-12 lg:flex-row lg:items-start lg:gap-18">
          <div className="min-w-0 max-w-[700px] lg:flex-[1.5]">
            {/*
              설명이 없는 장소가 적지 않다 — 원본이 분류에 따라 overview를 거의 주지 않는다. 자리를
              그냥 비워두면 화면이 고장 난 것처럼 보이므로 없다는 사실을 밝힌다. 추천 점수에서는
              데이터 완성도로 이미 감점된다(PlaceCompleteness).
            */}
            <p className={`text-lg/[1.7] text-pretty ${place.overview ? '' : 'text-text-soft'}`}>
              {place.overview || t('placeDetail.noOverview')}
            </p>
            {place.overview && place.translationSource === 'TRANSLATE' && (
              <p className="mt-5 text-sm text-text-soft">{t('placeDetail.machineTranslation')}</p>
            )}
          </div>
          <div className="min-w-0 lg:flex-1">
            <KakaoMap className="h-[320px] w-full bg-bg-elevated" markers={markers} />
            {/* 공유 창은 이 줄을 기준으로 열린다 */}
            <div className="relative mt-4 flex max-w-[420px]">
              <ShareButton
                className=""
                title={place.title ?? ''}
                description={place.overview ?? undefined}
                imageUrl={place.firstImage ?? undefined}
              />
            </div>
          </div>
        </div>

        {/* 주변 장소 — 0개면 섹션째 숨긴다 */}
        {nearby.length > 0 && (
          <section className="mt-22">
            <h2 className="hg-section-title">{t('placeDetail.nearby')}</h2>
            <div className="mt-9 grid grid-cols-2 gap-x-5 gap-y-8 md:grid-cols-4">
              {nearby.slice(0, 4).map((n) => (
                <Card
                  key={n.place.placeId}
                  to={`/places/${n.place.placeId}`}
                  title={n.place.title}
                  titleLocal={n.place.titleLocal}
                  distance={`${n.distanceKm.toFixed(1)}km`}
                  imageUrl={n.place.firstImage}
                />
              ))}
            </div>
          </section>
        )}
      </Container>
    </div>
  )
}

/** 사진과 색면의 자리. 불러오는 중에도 같은 크기를 쓴다. 색면이 길면 사진도 같이 늘어난다. */
const PHOTO = 'hg-sleeve hg-sleeve-panel relative min-h-[clamp(320px,42vw,600px)] min-w-0 lg:flex-[1.45]'
const PANEL =
  'hg-gutter-right flex min-w-0 flex-col justify-between gap-9 pt-12 pb-10 pl-6 lg:flex-1 lg:pl-[clamp(24px,3.4vw,48px)]'

export default PlaceDetail
