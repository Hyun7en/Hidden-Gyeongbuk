import { useState } from 'react'
import type { RegionResponse } from '../api/types'

/**
 * 소개와 404 화면의 큰 사진을 빌려 오는 지역(문경). V2 마이그레이션이 15곳을 한 번에 넣은 순서라
 * 어느 환경에서나 14번이다.
 */
const PHOTO_REGION_ID = 14

/** 색면 옆의 지역 사진. 자리 크기가 정해져 있어 사진이 늦거나 없어도 배치가 그대로다. */
function RegionPhoto({ regions, className }: { regions: RegionResponse[] | null; className: string }) {
  const [failed, setFailed] = useState(false)
  const src = regions?.find((r) => r.regionId === PHOTO_REGION_ID)?.firstImage

  return (
    <div className={`hg-sleeve min-w-0 ${className}`}>
      {src && !failed && (
        <img src={src} alt="" className="h-full w-full object-cover" onError={() => setFailed(true)} />
      )}
    </div>
  )
}

export default RegionPhoto
