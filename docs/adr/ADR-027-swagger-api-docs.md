# ADR-027 · API 문서 = springdoc(Swagger UI), 운영에서도 공개 · /api만

**상태** Accepted (정본 위치는 ADR-033으로 변경)
**작성일자** 2026-12-06

## 컨텍스트

API 명세의 정본은 Notion API 명세서인데, 외부(포트폴리오를 보는 사람)는 Notion을 볼 수 없고 저장소만으로는
엔드포인트를 한눈에 확인할 방법이 없다. 링크 하나로 열리는 문서가 필요하다.

이 서비스는 로그인·회원·개인정보가 없고, 공개 `/api` 10개는 프론트가 이미 누구나 호출한다. 운영용 `/internal/*`는
`@Profile("local")`이라 운영에는 빈 자체가 없다. Spring Security는 쓰지 않는다.

## 결정

springdoc-openapi(2.10.x, Boot 3.5용)로 `/v3/api-docs`·`/swagger-ui.html`을 **운영에서도 켠다.** 문서 범위는
`springdoc.paths-to-match: /api/**`로 한정하고, 문서의 서버 주소는 상대경로 `/`로 고정한다.
**정본은 계속 Notion API 명세서**이고 Swagger는 코드에서 자동 생성되는 참고용이다.

## 근거

- 운영에서 꺼 두면 외부에서 볼 수 없어 도입 목적이 사라진다.
- 문서에 나오는 것은 이미 공개된 `/api`뿐이라 새로 노출되는 것이 없다. `/internal`은 운영에 존재하지 않고,
  `paths-to-match`가 로컬 문서에서도 걸러 낸다.
- 운영은 Cloudflare Tunnel이 https를 종단하고 앱엔 http로 넘긴다. springdoc 기본 서버 주소는 `http://…`가 되어
  "Try it out"이 mixed content로 막히므로 상대경로로 고정한다(전역 `forward-headers-strategy`는 건드리지 않는다).

## 결과

- 이력서·포트폴리오에 `https://hiddengyeongbuk.com/swagger-ui.html`을 걸 수 있다.
- "Try it out"은 켜 둔다. 추천 API도 MySQL만 조회해 외부 비용이 없다.
- 감수: 문서가 Notion과 둘이 된다. 어긋나면 Notion이 정본이다. 컨트롤러에 `@Tag`·`@Operation` 어노테이션이 붙는다.
- SPA 폴백(`SpaForwardingConfig`)과 공존하는지는 `ApiDocsTest`가 확인한다.

## 대안

① 로컬 프로파일에서만 켜기 — 외부에서 볼 수 없어 목적에 맞지 않음 → 배제
② Spring REST Docs — 문서·동작 일치가 강하지만 테스트·빌드 설정 부담이 이 규모에 과함 → 배제
③ 생성된 `openapi.json`만 저장소에 커밋 — GitHub이 렌더링하지 않아 바로 볼 수 없음 → 배제

## 후속 주석

**2026-12-27** — 백엔드가 만든 문서를 `backend/openapi.json`으로도 커밋한다(#102). 위 대안 ③은 사람이 볼 문서로서 배제한 것이고, 이 파일은 프론트와 형식을 대조하는 데 쓴다. 볼 문서는 계속 Swagger UI다.

*흐름*: 백엔드 테스트가 이 파일을 지금 코드의 문서와 비교하고, 프론트 타입(`frontend/src/api/schema.ts`)은 이 파일에서 생성한다. 응답 필드를 바꾸고 프론트를 맞추지 않으면 CI가 실패한다.

*null 구분*: 응답 DTO에서 null이 올 수 있는 필드에 `@Nullable`을 붙인다. 붙이지 않은 필드는 항상 값이 있는 것으로 생성된다. 응답 JSON은 바뀌지 않는다.
