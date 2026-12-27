import type { paths } from './schema.ts'
import type {
  CourseListResponse,
  CourseRecommendRequest,
  HubResponse,
  MetaOptionsResponse,
  MetaLanguagesResponse,
  PlaceDetailResponse,
  PlacePageResponse,
  RegionResponse,
  RegionDetailResponse,
  PlaceNearbyResponse,
} from './types'

// 기본값은 same-origin 상대 경로 — 개발은 Vite 프록시(vite.config.ts)가 /api를
// 백엔드로 전달하고, 배포에서 백엔드 도메인이 다르면 VITE_API_BASE_URL로 지정한다.
const BASE_URL = import.meta.env.VITE_API_BASE_URL ?? ''

/**
 * 백엔드 표준 에러 포맷 `{ error: { code, message } }`를 그대로 실어 나른다.
 *
 * <p><b>코드를 문자열에 녹이지 않고 필드로 남기는 이유</b>: 화면이 코드에 따라 다르게 반응해야
 * 한다. 422 `NO_COURSE_FOUND`는 고장이 아니라 "조건이 좁다"는 뜻이라 재시도 버튼이 아니라
 * 조건 완화 안내를 띄워야 한다(화면 설계서 C3).
 */
export class ApiRequestError extends Error {
  // 생성자 파라미터 프로퍼티는 쓰지 않는다 — tsconfig의 erasableSyntaxOnly가 막는다(타입만
  // 지우면 되는 문법만 허용). 필드를 명시적으로 선언한다.
  readonly code: string
  readonly status: number

  constructor(code: string, status: number, message: string) {
    super(message)
    this.name = 'ApiRequestError'
    this.code = code
    this.status = status
  }
}

/** 화면이 안내 문구를 고를 때 쓰는 오류 코드(`lib/errorDescription.ts`). */
export function errorCode(err: unknown): string {
  return err instanceof ApiRequestError ? err.code : 'INTERNAL_ERROR'
}

type Method = 'get' | 'post'
/** 그 메서드가 있는 주소만 남긴다. 없는 메서드는 `schema.ts`에 `never`로 적혀 있다. */
type PathOf<M extends Method> = {
  [P in keyof paths]: paths[P][M] extends { responses: unknown } ? P : never
}[keyof paths]
type ParametersOf<P extends keyof paths, M extends Method> = paths[P][M] extends { parameters: infer T } ? T : never
type ResponseOf<P extends keyof paths, M extends Method> = paths[P][M] extends {
  responses: { 200: { content: infer C } }
}
  ? C[keyof C]
  : never

/**
 * 주소, 메서드, 쿼리와 경로 변수의 이름, 응답 타입을 백엔드의 API 문서에서 만든 `schema.ts`와 대조한다.
 * 백엔드에서 이름이 바뀌면 여기를 부르는 곳에서 빌드가 실패한다. 값이 `undefined`인 쿼리는 보내지 않는다.
 */
async function request<M extends Method, P extends PathOf<M>>(
  method: M,
  path: P,
  parameters: ParametersOf<P, M>,
  body?: unknown,
): Promise<ResponseOf<P, M>> {
  const { path: variables = {}, query = {} } = parameters as Record<'path' | 'query', Record<string, unknown> | undefined>
  const search = new URLSearchParams()
  for (const [name, value] of Object.entries(query)) {
    if (value !== undefined) search.set(name, String(value))
  }
  // URLSearchParams.size는 Safari 17부터라 문자열로 비었는지 본다.
  const qs = search.toString()
  const url = path.replace(/\{(\w+)\}/g, (_, name: string) => String(variables[name])) + (qs ? `?${qs}` : '')

  const res = await fetch(`${BASE_URL}${url}`, {
    method: method.toUpperCase(),
    headers: { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  }).catch((err: unknown) => {
    // 응답 자체를 받지 못한 경우뿐이다. 연결을 확인하라는 안내는 이때만 맞다.
    throw new ApiRequestError('NETWORK_ERROR', 0, String(err))
  })
  // 본문이 우리 형식이 아닐 수 있어 HTTP 상태로 정한다. 없는 API 주소의 404도 마찬가지다.
  if (res.status === 429) throw new ApiRequestError('TOO_MANY_REQUESTS', 429, '429')
  if (!res.ok) {
    let code = res.status === 404 ? 'NOT_FOUND' : 'INTERNAL_ERROR'
    let detail = `${res.status}`
    try {
      const body = (await res.json()) as { error?: { code?: string; message?: string } }
      if (body.error?.code) code = body.error.code
      if (body.error?.message) detail = `${code}: ${body.error.message}`
    } catch {
      // 에러 바디가 JSON이 아니면 상태코드만 사용
    }
    throw new ApiRequestError(code, res.status, detail)
  }
  return res.json() as Promise<ResponseOf<P, M>>
}

/**
 * 거점 목록. **`lang`을 반드시 넘긴다** — 거점명·설명이 요청 언어로 해석되어 오는 값이라
 * 생략하면 백엔드가 기준 언어(ko)로 떨어뜨려, 영문 사용자에게 "안동 / 전통·자연·사찰"이
 * 그대로 나간다. 이 값이 거점 선택 칩·지역 배지·추천 결과 헤더에 직접 렌더링된다.
 */
export function fetchHubs(lang = 'en'): Promise<HubResponse[]> {
  return request('get', '/api/hubs', { query: { lang } })
}

/**
 * 셀렉터 옵션(API 명세서 §2.3). 코드와 **요청 언어로 해석된 라벨**이 함께 온다 —
 * 프론트가 자체 라벨 사전을 갖지 않게 해서 언어를 늘릴 때 백엔드 한 곳만 고치면 되게 한다.
 */
export function fetchMetaOptions(lang = 'en'): Promise<MetaOptionsResponse> {
  return request('get', '/api/meta/options', { query: { lang } })
}

/** 지원 언어 목록(API 명세서 §2.4). 언어 선택기와 소개 화면 커버리지가 쓴다. */
export function fetchLanguages(): Promise<MetaLanguagesResponse> {
  return request('get', '/api/meta/languages', {})
}

/**
 * 지역 목록. `hubId`를 주면 그 거점 소속 지역이 상단에 오도록 정렬되고, 생략하면
 * 전체 지역을 기본 순서로 준다(API 명세서 §2.2) — 홈의 지역 카탈로그가 후자를 쓴다.
 */
export function fetchRegions(params: { hubId?: number; lang?: string } = {}): Promise<RegionResponse[]> {
  return request('get', '/api/regions', { query: { hubId: params.hubId, lang: params.lang || undefined } })
}

export function fetchRegion(regionId: number, lang = 'en'): Promise<RegionDetailResponse> {
  return request('get', '/api/regions/{regionId}', { path: { regionId }, query: { lang } })
}

export function recommendCourses(body: CourseRecommendRequest, lang = 'en'): Promise<CourseListResponse> {
  return request('post', '/api/courses/recommend', { query: { lang } }, body)
}

export function searchPlaces(
  // tag·category는 폐기됐다 — 분류축이 placeType 하나로 합쳐졌다(ADR-024).
  params: { regionId?: number; placeType?: string; keyword?: string; page?: number; size?: number },
  lang = 'en',
): Promise<PlacePageResponse> {
  return request('get', '/api/places', {
    query: {
      lang,
      regionId: params.regionId,
      placeType: params.placeType || undefined,
      keyword: params.keyword || undefined,
      page: params.page,
      size: params.size,
    },
  })
}

/** 주변 장소(FR-S-04). 좌표 기준이라 캐싱 대상이 아니다 — 키 공간이 사실상 무한하다. */
export function fetchNearby(
  params: { lat: number; lng: number; radius?: number },
  lang = 'en',
): Promise<PlaceNearbyResponse[]> {
  return request('get', '/api/places/nearby', {
    query: { lat: params.lat, lng: params.lng, lang, radius: params.radius },
  })
}

export function fetchPlaceDetail(placeId: number, lang = 'en'): Promise<PlaceDetailResponse> {
  return request('get', '/api/places/{placeId}', { path: { placeId }, query: { lang } })
}
