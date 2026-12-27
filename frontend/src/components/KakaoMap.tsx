import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { loadKakaoMaps } from '../lib/kakaoMaps'

export type MapMarker = {
  lat: number
  lng: number
  label: string
  order?: number
  /** 며칠째 일정인지. 홀수 날과 짝수 날의 핀과 동선 색이 다르다. */
  day?: number
}

const isEvenDay = (m: MapMarker) => m.day !== undefined && m.day % 2 === 0

function KakaoMap({ markers, drawRoute, className }: { markers: MapMarker[]; drawRoute?: boolean; className?: string }) {
  const { t } = useTranslation()
  const containerRef = useRef<HTMLDivElement>(null)
  const [error, setError] = useState(false)

  // 호출부가 markers 배열을 렌더마다 새로 만들기 때문에 배열 참조를 그대로 의존성에 넣으면
  // 부모가 리렌더링될 때마다(언어 전환, 허브 목록 도착 등) 지도가 통째로 재생성되며 깜빡인다.
  // 내용 기반 키로 비교해 실제 마커가 달라졌을 때만 다시 그린다.
  const markersKey = JSON.stringify(markers)
  const markersRef = useRef(markers)
  markersRef.current = markers

  useEffect(() => {
    const markers = markersRef.current
    if (!containerRef.current || markers.length === 0) return
    let cancelled = false
    setError(false)

    loadKakaoMaps()
      .then((kakao) => {
        if (cancelled || !containerRef.current) return

        const map = new kakao.maps.Map(containerRef.current, {
          center: new kakao.maps.LatLng(markers[0].lat, markers[0].lng),
          level: 6,
        })

        const bounds = new kakao.maps.LatLngBounds()
        markers.forEach((m) => {
          const position = new kakao.maps.LatLng(m.lat, m.lng)
          bounds.extend(position)

          const content = document.createElement('div')
          content.title = m.label
          content.className = m.order ? `hg-pin ${isEvenDay(m) ? 'hg-pin-day2' : ''}` : 'hg-pin hg-pin-hub'
          if (m.order) content.textContent = String(m.order)

          new kakao.maps.CustomOverlay({ position, content, yAnchor: 0.5 }).setMap(map)
        })

        if (markers.length > 1) {
          map.setBounds(bounds)
          if (drawRoute) {
            // 선은 SDK가 그려서 CSS 변수를 모른다. 핀과 같은 색을 지도 요소에서 읽어 넘긴다.
            const colors = getComputedStyle(containerRef.current)
            markers.slice(1).forEach((to, i) => {
              const from = markers[i]
              // 거점에서 나오는 길은 첫 장소의 날에 속한다. 날이 바뀌는 구간만 점선이다.
              const changesDay = from.day !== undefined && from.day !== to.day
              new kakao.maps.Polyline({
                path: [from, to].map((m) => new kakao.maps.LatLng(m.lat, m.lng)),
                strokeWeight: 2.5,
                strokeColor: colors.getPropertyValue(isEvenDay(changesDay ? from : to) ? '--day-2' : '--day-1').trim(),
                strokeOpacity: 1,
                strokeStyle: changesDay ? 'shortdash' : 'solid',
              }).setMap(map)
            })
          }
        }
      })
      .catch(() => {
        if (!cancelled) setError(true)
      })

    return () => {
      cancelled = true
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [markersKey, drawRoute])

  if (markers.length === 0 || error) {
    return (
      <div className={className}>
        <div className="flex h-full items-center justify-center text-sm text-text-soft">
          {error ? t('common.mapLoadFailed') : t('common.mapNoLocation')}
        </div>
      </div>
    )
  }

  // 같은 요소에 지도를 다시 만들면 이전 지도가 지워지지 않고 쌓인다. key를 바꿔 요소째 새로 만든다.
  return <div key={markersKey} ref={containerRef} className={`hg-map ${className ?? ''}`} />
}

export default KakaoMap
