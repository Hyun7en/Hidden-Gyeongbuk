import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { placeNames } from '../lib/placeNames'

/**
 * 장소 카드와 지역 카드(`hg-card`). 상자 없이 각진 사진과 글자만 둔다. 지역 카드는 사진과 이름이 더 크고
 * 한글 이름이 이름 옆에 놓인다.
 *
 * 폭은 카드가 아니라 놓이는 자리(그리드 칸, 홈의 가로 줄)가 정한다.
 *
 * 디자인 시스템 원본과 달리 `<Link>`로 만든다. 자체 뒤로가기를 없앴으므로(ADR-022) 브라우저
 * 뒤로가기가 유일한 복귀 경로인데, 그게 성립하려면 이동이 실제 링크여야 한다.
 */
function Card({
  to,
  title,
  titleLocal,
  subtitle,
  distance,
  imageUrl,
  variant = 'place',
}: {
  to: string
  title: string | null
  titleLocal: string | null
  subtitle?: string
  /** 주변 장소의 거리. 한글 이름과 한 줄에 놓인다. */
  distance?: string
  imageUrl?: string | null
  variant?: 'place' | 'region'
}) {
  const { t } = useTranslation()
  // 원본 CDN이 사진을 내리면 URL은 남고 로딩만 실패한다. 그때는 사진이 없는 것과 같은 자리로 떨어뜨린다.
  const [failed, setFailed] = useState(false)
  const { name, local } = placeNames(title, titleLocal)

  return (
    <Link to={to} className={`hg-card hg-card-${variant}`}>
      {imageUrl && !failed ? (
        // 바로 아래에 이름이 글자로 있어 alt를 비운다 — 채우면 링크 이름이 두 번 읽힌다.
        <img src={imageUrl} alt="" loading="lazy" className="hg-img" onError={() => setFailed(true)} />
      ) : (
        <div className="hg-img hg-img-empty">{t('placeDetail.noPhoto')}</div>
      )}
      <div className="hg-body">
        <p className="hg-title">
          {name}
          {variant === 'region' && local && <span lang="ko">{local}</span>}
        </p>
        {variant === 'place' && (local || distance) && (
          <p className="hg-meta">
            {local && (
              <span lang="ko" className={distance ? '' : 'text-text'}>
                {local}
              </span>
            )}
            {distance && <span className="flex-none">{distance}</span>}
          </p>
        )}
        {subtitle && <p className="hg-meta">{subtitle}</p>}
      </div>
    </Link>
  )
}

export default Card
