import type { components } from './schema.ts'

/**
 * 백엔드 DTO의 타입에 화면에서 쓰는 이름을 붙인다. 필드는 여기에 적지 않는다.
 *
 * `schema.ts`는 백엔드 코드에서 만든 `backend/openapi.json`으로 생성한다(`npm run api:types`).
 * 둘 중 하나라도 코드와 어긋나면 CI가 실패하므로, 응답 필드가 바뀌면 프론트도 함께 고치게 된다.
 *
 * 언어별 필드(nameKo/nameEn)는 없다. 백엔드가 요청 언어로 해석한 값 하나를 주고, 실제 사용된
 * 언어를 resolvedLang으로 알린다. 언어를 늘려도 응답 스키마가 바뀌지 않게 하기 위함이다(ADR-018).
 */
type Schemas = components['schemas']

/**
 * 관광공사 신분류체계 대분류 코드(ADR-024). 표시 라벨은 `GET /api/meta/options`가 요청
 * 언어로 해석해 준다(API 명세서 §2.3) — 프론트가 자체 사전을 갖지 않는다.
 */
export type PlaceType = PlaceSummaryResponse['placeType']

/**
 * 관심사는 별도 어휘가 아니라 장소 분류와 같은 값이다(ADR-024). 타입 별칭으로 남긴 것은
 * 호출부에서 "이 자리는 관심사"라는 의도가 읽히게 하기 위함이다.
 */
export type Interest = PlaceType

export type Difficulty = CourseRecommendRequest['difficulty']

export type HubResponse = Schemas['HubResponse']
export type RegionResponse = Schemas['RegionResponse']
/** 지역 상세(S2). 목록과 달리 소개 글과 이미지를 준다. */
export type RegionDetailResponse = Schemas['RegionDetailResponse']

export type MetaOption = Schemas['Option']
/** `interests`는 `placeTypes`와 항상 같은 목록이다 — 분류축이 하나로 합쳐졌다(ADR-024). */
export type MetaOptionsResponse = Schemas['MetaOptionsResponse']
export type MetaLanguagesResponse = Schemas['MetaLanguagesResponse']

export type PlaceSummaryResponse = Schemas['PlaceSummaryResponse']
/** `resolvedLang`은 목록 전체의 해석 결과다. 항목별 폴백은 상세의 translationSource로 확인한다. */
export type PlacePageResponse = Schemas['PageResponsePlaceSummaryResponse']
/**
 * `addrLocal`은 현지 표기 주소(한국어)이고 요청 언어와 무관하게 온다 — 택시 기사에게 보여주는
 * 용도라, 번역된 주소만으로는 실제 이동이 불가능하다(User Persona §4-1). `resolvedLang`이 요청과
 * 다르면 폴백이 일어난 것이다.
 */
export type PlaceDetailResponse = Schemas['PlaceDetailResponse']
export type PlaceNearbyResponse = Schemas['PlaceNearbyResponse']

/** `rank`와 `score`는 내부 정렬 기준이며 UI에는 노출하지 않는다(화면 설계서 S4). */
export type CourseResponse = Schemas['CourseResponse']
/** 적용된 제약. 클라이언트가 "당일 3곳 이내" 같은 안내를 표시하는 근거. */
export type CourseConstraints = Schemas['Constraints']
/** `festivalDuringTrip`은 날짜가 확인된 축제만 센다. */
export type CourseListResponse = Schemas['CourseListResponse']
/**
 * `regionIds`는 0개 이상이고, 비었거나 없으면 거점 주변 전체에서 구성한다(ADR-019). 박 수는 서버가
 * 날짜에서 파생한다(ADR-020).
 */
export type CourseRecommendRequest = Schemas['CourseRecommendRequest']
