import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import type { CourseResponse, HubResponse } from '../api/types'
import KakaoMap, { type MapMarker } from './KakaoMap'
import ShareButton from './ShareButton'
import { ButtonLink } from './Button'
import { googleRouteUrl } from '../lib/directions'
import { placeNames } from '../lib/placeNames'

/**
 * 코스 하나의 지도와 일정. S4의 모바일 아코디언 패널과 데스크톱 우측 영역이 <b>같은 것</b>을
 * 보여줘야 해서 컴포넌트로 뺐다 — 두 벌로 두면 한쪽만 고치는 사고가 난다.
 *
 * <p>일정은 번호가 붙은 목록이고, 번호는 여행 전체에서 이어지며 지도 핀의 번호와 같다. 홀수 날과
 * 짝수 날은 색이 다르다. 숙소는 들르는 순서가 아니라서 번호 없이 그날 맨 아래에 둔다.
 *
 * <p>순위·점수는 여기 없다. 고를 때 쓰는 정보가 아니라 내부 정렬 기준이라 노출하지 않는다
 * (화면 설계서 S4).
 */
function CourseItinerary({
  course,
  hub,
  title,
  compact = false,
}: {
  course: CourseResponse
  hub?: HubResponse
  title: string
  /** 모바일 아코디언 패널. 이름은 접는 버튼에 이미 있어 다시 쓰지 않는다. */
  compact?: boolean
}) {
  const { t } = useTranslation()

  // CoursePlaceResponse.order는 날마다 1로 돌아가므로 쓸 수 없어 통짜 순번을 다시 매긴다. 좌표가
  // 없는 장소도 번호를 차지한다 — 지도에서만 빠져야 목록과 핀의 번호가 어긋나지 않는다.
  let number = 0
  const days = course.days.map((d) => ({ ...d, places: d.places.map((p) => ({ ...p, number: ++number })) }))

  const located = days.flatMap((d) =>
    d.places.flatMap((p) =>
      p.lat != null && p.lng != null
        ? [{ lat: p.lat, lng: p.lng, label: p.title ?? '', order: p.number, day: d.day }]
        : [],
    ),
  )
  // 거점을 맨 앞에 둬야 선이 출발지에서 시작한다(Hub-and-Spoke).
  const routeMarkers: MapMarker[] = [...(hub ? [{ lat: hub.lat, lng: hub.lng, label: hub.name }] : []), ...located]
  const routeUrl = googleRouteUrl(located)

  return (
    <div>
      <KakaoMap
        className={`hg-sleeve hg-sleeve-map w-full ${compact ? 'h-[360px]' : 'h-[400px]'}`}
        markers={routeMarkers}
        drawRoute
      />

      <div className={compact ? 'px-6 pt-7 pb-10' : 'pt-8'}>
        <div className="mb-9 flex flex-wrap items-center justify-between gap-5">
          {!compact && <h2 className="flex-[1_1_320px] text-[30px]/[1.15] font-bold tracking-[-0.03em]">{title}</h2>}
          {/* 공유 창은 이 줄을 기준으로 열린다 — 버튼을 기준으로 하면 좁은 화면에서 왼쪽 밖으로 나간다. */}
          <div className={`relative flex gap-2.5 ${compact ? 'w-full' : ''}`}>
            {routeUrl && (
              <ButtonLink to={routeUrl} external>
                {t('recommendResults.directions')}
              </ButtonLink>
            )}
            <ShareButton className="" title={title} description={factsOf(course)} />
          </div>
        </div>

        <div className="hg-days">
          {days.map((day) => (
            <div key={day.day} className={`hg-day ${day.day % 2 === 0 ? 'hg-day-2' : ''}`}>
              <h3>{t('courseDetail.day', { day: day.day })}</h3>
              <ol>
                {day.places.map((place) => (
                  <li key={place.placeId}>
                    <Link to={`/places/${place.placeId}`} className="hg-stop">
                      <b>{place.number}</b>
                      <Names title={place.title} titleLocal={place.titleLocal} />
                    </Link>
                  </li>
                ))}
              </ol>
              {day.lodging && (
                <div className="hg-lodging">
                  {t('courseDetail.lodging')}
                  <Link to={`/places/${day.lodging.placeId}`}>
                    <Names title={day.lodging.title} titleLocal={day.lodging.titleLocal} />
                  </Link>
                </div>
              )}
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}

/** 이름과 그 아래의 한글 이름. */
function Names({ title, titleLocal }: { title: string | null; titleLocal: string | null }) {
  const { name, local } = placeNames(title, titleLocal)
  return (
    <span className="hg-names">
      <strong>{name}</strong>
      {local && <span lang="ko">{local}</span>}
    </span>
  )
}

/** 공유 메시지에 실릴 한 줄 요약. */
function factsOf(course: CourseResponse): string {
  const placeCount = course.days.reduce((sum, d) => sum + d.places.length, 0)
  return `${placeCount} ${placeCount === 1 ? 'place' : 'places'} · ${course.totalDistanceKm.toFixed(1)}km`
}

export default CourseItinerary
