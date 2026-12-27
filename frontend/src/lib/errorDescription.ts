import type { TFunction } from 'i18next'

/**
 * 오류 화면에서 무엇을 하면 되는지 알리는 문구. 오류 코드마다 `errors`에 하나씩 있고, 모르는 코드면
 * `INTERNAL_ERROR`의 문구다. 연결이 끊긴 경우만 화면마다 다른 문구(`networkKey`)를 쓸 수 있다.
 */
export function errorDescription(t: TFunction, code: string, networkKey = 'errors.NETWORK_ERROR'): string {
  return t([code === 'NETWORK_ERROR' ? networkKey : `errors.${code}`, 'errors.INTERNAL_ERROR'])
}
