import { test as base, expect, type Page } from '@playwright/test'
import type {
  CourseListResponse,
  CourseRecommendRequest,
  HubResponse,
  MetaLanguagesResponse,
  MetaOptionsResponse,
  PlaceDetailResponse,
  PlaceNearbyResponse,
  PlacePageResponse,
  PlaceSummaryResponse,
  RegionDetailResponse,
  RegionResponse,
} from '../src/api/types.ts'

export type Lang = 'en' | 'ko'

/** 언어별 값을 고른다. 서버가 요청 언어로 해석해 한 값만 주는 것을 흉내 낸다. */
const pick = (lang: Lang, en: string, ko: string) => (lang === 'ko' ? ko : en)
/** 국문 이름 필드. 국문 요청이면 null이다. */
const local = (lang: Lang, ko: string) => (lang === 'ko' ? null : ko)

const REGIONS = [
  ['Andong', '안동'],
  ['Yeongju', '영주'],
] as const

const TYPES = [
  ['HS', 'History', '역사'],
  ['EV', 'Festivals & Events', '축제·행사'],
  ['NA', 'Nature', '자연'],
  ['AC', 'Stays', '숙박'],
] as const

/** 영문 제목에는 실제 데이터처럼 괄호 속 한글이 붙어 있다. */
const PLACES = [
  { id: 1, type: 'HS', region: 1, en: 'Hahoe Folk Village (하회마을)', ko: '하회마을' },
  { id: 2, type: 'EV', region: 1, en: 'Andong Mask Dance Festival', ko: '안동국제탈춤페스티벌' },
  { id: 3, type: 'NA', region: 2, en: 'Sobaeksan National Park', ko: '소백산국립공원' },
  { id: 4, type: 'HS', region: 2, en: 'Buseoksa Temple', ko: '부석사' },
  { id: 5, type: 'AC', region: 1, en: 'Kase Hotel (formerly Andong Kase) (케이스호텔((주)안동케이스))', ko: '케이스호텔((주)안동케이스)' },
] as const

export const ADDRESS_KO = '경상북도 안동시 풍천면 전서로 186'
export const TOTAL_PLACES = 25
const FESTIVAL = { startDate: '2027-09-24', endDate: '2027-10-03' }

function summary(lang: Lang, id: number): PlaceSummaryResponse {
  const p = PLACES[(id - 1) % PLACES.length]
  return {
    placeId: id,
    placeType: p.type,
    regionId: p.region,
    title: pick(lang, p.en, p.ko),
    titleLocal: local(lang, p.ko),
    addr: pick(lang, '186 Jeonseo-ro, Andong-si', ADDRESS_KO),
    lat: 36.5 + p.id / 100,
    lng: 128.5 + p.id / 100,
    firstImage: '/photo.svg',
  }
}

function regions(lang: Lang): RegionResponse[] {
  return REGIONS.map(([en, ko], i) => ({
    regionId: i + 1,
    name: pick(lang, en, ko),
    nameLocal: local(lang, ko),
    hubId: 1,
    lat: 36.5,
    lng: 128.7,
    firstImage: '/photo.svg',
    resolvedLang: lang,
  }))
}

function hubs(lang: Lang): HubResponse[] {
  return [
    {
      hubId: 1,
      code: 'ANDONG',
      name: pick(lang, 'Andong', '안동'),
      description: null,
      lat: 36.57,
      lng: 128.67,
      resolvedLang: lang,
    },
  ]
}

function options(lang: Lang): MetaOptionsResponse {
  const placeTypes = TYPES.map(([code, en, ko]) => ({ code, label: pick(lang, en, ko) }))
  return {
    placeTypes,
    interests: placeTypes,
    hubs: [],
    difficulties: [
      { code: 'EASY', label: pick(lang, 'Easy', '쉬움') },
      { code: 'NORMAL', label: pick(lang, 'Normal', '보통') },
    ],
    resolvedLang: lang,
  }
}

function detail(lang: Lang, id: number): PlaceDetailResponse {
  const s = summary(lang, id)
  return {
    ...s,
    addrLocal: ADDRESS_KO,
    tel: '054-840-3400',
    overview: pick(lang, 'A place where tradition remains in everyday life.', '전통이 일상에 남아 있는 곳입니다.'),
    images: ['/photo.svg'],
    resolvedLang: lang,
    translationSource: 'OFFICIAL',
    festival: s.placeType === 'EV' ? FESTIVAL : null,
  }
}

function courses(lang: Lang, trip: CourseRecommendRequest): CourseListResponse {
  const place = (id: number, order: number) => ({ order, ...summary(lang, id) })
  // 서버가 준 순서가 곧 추천 순서다. 거리가 짧은 코스를 뒤에 두어 화면이 다시 정렬하면 드러나게 한다.
  return {
    courses: [
      { rank: 1, km: 42.5, first: [1, 2], second: [3, 4] },
      { rank: 2, km: 18.3, first: [4, 3], second: [2, 1] },
    ].map(({ rank, km, first, second }) => ({
      rank,
      score: 90 - rank,
      breakdown: { interest: 1, access: 1, dispersion: 1, completeness: 1 },
      hubId: 1,
      totalDistanceKm: km,
      regionCount: 2,
      days: [
        {
          day: 1,
          places: first.map((id, i) => place(id, i + 1)),
          lodging: { placeId: 5, title: summary(lang, 5).title, titleLocal: summary(lang, 5).titleLocal },
        },
        { day: 2, places: second.map((id, i) => place(id, i + 1)), lodging: null },
      ],
    })),
    constraints: { placeCount: 4, maxDistanceKm: 200, lodgingCount: 1 },
    resolvedLang: lang,
    festivalDuringTrip: trip.startDate <= FESTIVAL.endDate && trip.endDate >= FESTIVAL.startDate,
  }
}

function respond(url: URL, body: unknown): unknown {
  const lang = (url.searchParams.get('lang') ?? 'ko') as Lang
  const path = url.pathname
  if (path === '/api/hubs') return hubs(lang)
  if (path === '/api/regions') return regions(lang)
  if (path === '/api/regions/1') {
    return { ...regions(lang)[0], description: 'Andong keeps Confucian culture alive.', images: ['/photo.svg'] } satisfies RegionDetailResponse
  }
  if (path === '/api/meta/options') return options(lang)
  if (path === '/api/meta/languages') return { languages: [], default: 'ko' } satisfies MetaLanguagesResponse
  if (path === '/api/courses/recommend') return courses(lang, body as CourseRecommendRequest)
  if (path === '/api/places/nearby') {
    return [3, 4].map((id) => ({ place: summary(lang, id), distanceKm: id / 2 })) satisfies PlaceNearbyResponse[]
  }
  if (path === '/api/places') {
    const q = url.searchParams
    const page = Number(q.get('page') ?? 0)
    const size = Number(q.get('size') ?? 20)
    const found = Array.from({ length: TOTAL_PLACES }, (_, i) => summary(lang, i + 1))
      .filter((p) => !q.get('regionId') || p.regionId === Number(q.get('regionId')))
      .filter((p) => !q.get('placeType') || p.placeType === q.get('placeType'))
      .filter((p) => !q.get('keyword') || p.title?.toLowerCase().includes(q.get('keyword')!.toLowerCase()))
    return {
      content: found.slice(page * size, (page + 1) * size),
      page,
      size,
      totalElements: found.length,
      resolvedLang: lang,
    } satisfies PlacePageResponse
  }
  const id = path.match(/^\/api\/places\/(\d+)$/)?.[1]
  return id ? detail(lang, Number(id)) : undefined
}

/** 카카오 지도 SDK 대신 핀만 순서대로 붙이는 가짜. 실제 지도는 배포 전에 눈으로 확인한다. */
const KAKAO_STUB = `window.kakao = { maps: {
  load: (done) => done(),
  LatLng: class {}, LatLngBounds: class { extend() {} },
  Map: class { constructor(el) { this.el = el } setBounds() {} },
  CustomOverlay: class { constructor(o) { this.o = o } setMap(map) { map.el.append(this.o.content) } },
  Polyline: class { setMap() {} },
} }`

const PHOTO = '<svg xmlns="http://www.w3.org/2000/svg" width="8" height="6"><rect width="8" height="6" fill="#4b6b3c"/></svg>'

/** 백엔드, 지도, 사진을 가짜로 바꾼 화면. 화면 오류가 나면 테스트가 실패한다. */
export const test = base.extend<{ page: Page }>({
  page: async ({ page, baseURL }, run) => {
    const errors: string[] = []
    page.on('pageerror', (e) => errors.push(e.message))
    // 밖으로 나가는 요청은 모두 막는다. 나중에 등록한 규칙이 먼저 쓰인다.
    await page.route((url) => url.origin !== baseURL, (route) => route.abort())
    await page.route('https://dapi.kakao.com/**', (route) =>
      route.fulfill({ contentType: 'text/javascript', body: KAKAO_STUB }),
    )
    await page.route('**/photo.svg', (route) => route.fulfill({ contentType: 'image/svg+xml', body: PHOTO }))
    await page.route('**/api/**', (route) => {
      const json = respond(new URL(route.request().url()), route.request().postDataJSON())
      return json === undefined ? route.fulfill({ status: 404, json: {} }) : route.fulfill({ json })
    })
    await run(page)
    expect(errors).toEqual([])
  },
})

export { expect }
