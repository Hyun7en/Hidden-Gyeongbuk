import type { RegionResponse } from '../api/types'

/**
 * 홈과 코스 입력의 큰 사진을 빌려 오는 지역. 안동은 V2 마이그레이션이 가장 먼저 넣어 어느
 * 환경에서나 1번이다. 사용권을 확인한 사진이 정해지면 이 파일만 바꾸면 된다.
 */
const HERO_REGION_ID = 1

export function heroPhotoOf(regions: RegionResponse[] | null): string | null | undefined {
  return regions?.find((r) => r.regionId === HERO_REGION_ID)?.firstImage
}
