# Hidden Gyeongbuk

외국인 관광객이 경북 인구감소지역 15곳의 관광지를 탐색하고, 교통 거점(Hub) 기반 여행 코스를 추천받는 모바일 웹 서비스.

**서비스: https://hiddengyeongbuk.com**

<p>
  <img src="docs/images/home-mobile.png" width="280" alt="메인 화면">
  &nbsp;
  <img src="docs/images/recommend-results-mobile.png" width="280" alt="코스 추천 결과 화면">
</p>

기획부터 배포까지 단독 개발 (2026.07~11), 2026 관광데이터 활용 공모전 출품.

## 성과

| 문제 | 해결 | 결과 | 근거 |
|---|---|---|---|
| 관광 정보가 국문·영문 API에 따로 흩어져 있음 | 수집 → 매칭 → 병합 → 번역 4단계 파이프라인 | 장소 **1,302곳** 수집·통합 | [ADR-016](docs/adr/ADR-016-staging-pipeline.md), [ADR-026](docs/adr/ADR-026-llm-title-translation.md#L8) |
| 같은 장소인데 언어별 등록 좌표가 달라 국문·영문 짝을 놓침 | 좌표 후보 반경 1km → 5km, 확정은 이름 완전 일치로만(동명은 보류) | 매칭 **467 → 489쌍** (이름 일치 490쌍 중) | [ADR-016 후속 주석](docs/adr/ADR-016-staging-pipeline.md#L34), [IdentityGrouper.java](backend/src/main/java/com/hiddengyeongbuk/backend/ingest/IdentityGrouper.java#L35), [IdentityGrouperTest](backend/src/test/java/com/hiddengyeongbuk/backend/ingest/IdentityGrouperTest.java) |
| 장소마다 번역을 따로 조회하면 N+1 | 페이지의 장소 id로 번역을 IN 쿼리 한 번에 조회 | 목록 조회 쿼리 **3개로 고정** (장소 수와 무관) | [PlaceSearchQueryCountTest](backend/src/test/java/com/hiddengyeongbuk/backend/catalog/PlaceSearchQueryCountTest.java) |

**배포**: Docker(앱 + MySQL) 단일 서버, HTTPS는 Cloudflare Tunnel이 맡아 외부로 열린 포트는 SSH 하나뿐.

## 스택

- 백엔드: Spring Boot 3.5, Java 17, Gradle
- DB: MySQL 8.0 (Docker)
- 프론트: React SPA (Vite + TypeScript)
- 외부 API: 한국관광공사 TourAPI(KorService2/EngService2), Google Cloud Translation, Kakao Maps
  - Gemini는 **영문 제목 localization에만** 쓴다(ADR-026). 설명글·주소 번역은 Google Cloud Translation이 맡는다(ADR-013).

## 저장소 구조

```
hidden-gyeongbuk/
├── backend/            # Spring Boot
├── frontend/           # React (Vite + TypeScript)
├── docker-compose.yml  # app + mysql
├── .env.example
└── README.md
```

## 시작하기

### 1. 환경 변수 설정

```bash
cp .env.example .env
# .env: TOURAPI_SERVICE_KEY, TRANSLATE_API_KEY
cp frontend/.env.example frontend/.env
# frontend/.env: VITE_KAKAO_MAP_KEY (카카오 "JavaScript 키" — REST 키를 쓰면 동작하지 않는다)
```

### 2. 개발 실행 (프론트는 Vite dev 서버)

```bash
sudo service docker start           # WSL은 도커 데몬을 수동 기동해야 한다
docker compose up -d mysql          # 저장소 루트에서
cd backend && ./gradlew bootRun     # :8080, local 프로필로 뜬다
cd frontend && npm run dev          # :5173, /api를 8080으로 프록시
```

브라우저는 반드시 `localhost:5173`으로 열 것 — 카카오 도메인 등록이 호스트 문자열
단위라 `127.0.0.1`에서는 지도가 뜨지 않는다.

### 3. 테스트

```bash
cd backend && ./gradlew test
./gradlew integrationTest           # backend/에서. 임시 MySQL을 Docker로 띄운다. 로컬 DB는 쓰지 않는다
cd frontend && npx playwright install chromium   # 처음 한 번
npm run e2e                         # 핵심 기능 화면 테스트. 백엔드와 지도 키 없이 돈다
```

API 응답 형식을 바꾸면 `OpenApiContractTest`가 실패한다. 문서와 프론트 타입을 다시 만들고 프론트를 맞춘다.

```bash
cd backend && cp build/openapi.json openapi.json   # 실패한 테스트가 build/에 새 문서를 남긴다
cd frontend && npm run api:types
```

리눅스에서 `libgbm`, `libxkbcommon` 같은 시스템 라이브러리가 없어 브라우저가 뜨지 않으면
`npx playwright install --with-deps chromium`으로 설치한다(관리자 권한 필요).

### 4. 배포 실행 (단일 인스턴스가 API + 정적 번들을 함께 서빙)

React 번들은 백엔드 jar 안에 들어간다(ADR-002, 아키텍처 §8). 프론트를 따로 띄우지 않는다.

```bash
docker compose up --build -d        # :8080 하나로 화면과 API가 모두 뜬다
```

프로필을 지정하지 않으면 운영 설정(`prod`)으로 뜬다. 이때 `DB_PASSWORD`가 비어 있으면 기동하지
않는다. 로컬 전용 기능(`/internal/*`, SQL 로그)은 `local` 프로필에서만 켜지고, `./gradlew bootRun`이
`local`을 지정한다. IDE에서 직접 띄울 때는 `SPRING_PROFILES_ACTIVE=local`을 넣는다.

Docker 없이 jar만 만들려면:

```bash
cd frontend && npm run build
cd ../backend && ./gradlew bootJar -PskipFrontendBuild
DB_PASSWORD=... java -jar build/libs/*.jar
```

배포 전 카카오 디벨로퍼스에 **배포 도메인**을 등록할 것 — 지도는 [플랫폼] > Web,
공유는 [제품 링크 관리] > [웹 도메인]으로 **목록이 서로 다르다**.

## 더 읽을 것

- [`docs/adr/`](docs/adr/) — 기술·설계 결정과 그 근거. [`README`](docs/adr/README.md)에 결정
  요약표와 대체 관계 사슬이 있다. 인용하기 전에 대체 관계를 끝까지 확인한다.
- [`CLAUDE.md`](CLAUDE.md) — Claude Code 작업 규칙(패키지 구조, 코드 관행, 실측 함정).
- 설계 결정은 [`docs/adr/`](docs/adr/)에 있다.
