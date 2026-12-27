import type { TFunction } from 'i18next'
import { TOO_MANY_REQUESTS } from '../api/client'

/** 오류 화면에서 무엇을 하면 되는지 알리는 문구. 요청이 몰린 것이면 연결이 아니라 기다리라고 안내한다. */
export function errorDescription(t: TFunction, code: string, fallbackKey: string): string
export function errorDescription(t: TFunction, code: string, fallbackKey?: string): string | undefined
export function errorDescription(t: TFunction, code: string, fallbackKey?: string) {
  if (code === TOO_MANY_REQUESTS) return t('common.tooManyRequests')
  return fallbackKey && t(fallbackKey)
}
