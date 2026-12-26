// 코스 추천 응답 시간을 잰다(ADR-007). 로컬 서버에만 쓴다. 의존성은 없다(Node 22 이상).
//   node scripts/measure-recommend.mjs [http://localhost:8080]
//
// 추천 경로의 캐시는 courseRecommend 하나이고 키에 여행 날짜가 들어간다. 그래서
//   캐시 없음 = 요청마다 시작일을 하루씩 옮긴다(박 수는 같다)
//   캐시 있음 = 한 번 부른 조건을 그대로 다시 부른다
// 한 번 돌리면 캐시가 차므로 다시 잴 때는 서버를 새로 켠다.
const BASE = process.argv[2] ?? 'http://localhost:8080'
if (!['localhost', '127.0.0.1'].includes(new URL(BASE).hostname)) throw new Error('로컬 서버만 잰다')

const COUNT = 200 // 조건마다 재는 횟수
const WARMUP = 50 // 조건마다 버리는 횟수. JVM 예열용
const FIXED = { hubId: 1, difficulty: 'NORMAL', interests: ['HS', 'NA'] }

const day = (n) => new Date(Date.UTC(2027, 0, 1 + n)).toISOString().slice(0, 10)

async function call(regionIds, nights, start) {
  const body = JSON.stringify({ ...FIXED, regionIds, startDate: day(start), endDate: day(start + nights) })
  const from = performance.now()
  const res = await fetch(`${BASE}/api/courses/recommend?lang=en`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body,
  })
  const text = await res.text()
  const ms = performance.now() - from
  if (!res.ok) throw new Error(`${res.status} ${text}`)
  return ms
}

/** 작은 값부터 세어 p% 자리의 값(nearest-rank). */
const percentile = (values, p) => [...values].sort((a, b) => a - b)[Math.ceil((values.length * p) / 100) - 1]

const regions = await (await fetch(`${BASE}/api/regions?lang=en`)).json()
const all = regions.map((r) => r.regionId)
const one = [all[0]]
const cases = [
  { name: `1박, 한 지역(${regions[0].name})`, regionIds: one, nights: 1 },
  { name: `1박, ${all.length}곳`, regionIds: all, nights: 1 },
  { name: `14박, 한 지역(${regions[0].name})`, regionIds: one, nights: 14 },
  { name: `14박, ${all.length}곳`, regionIds: all, nights: 14 },
].map((c) => ({ ...c, cold: [], hot: [] }))

console.log(`서버를 켠 뒤 첫 추천 요청: ${(await call(all, 14, 0)).toFixed(0)}ms`)

// 네 조건을 번갈아 부른다. 한 조건씩 몰아서 재면 뒤에 잰 조건이 더 예열된 상태로 재진다.
for (let i = 1; i <= WARMUP + COUNT; i++) {
  for (const c of cases) {
    const ms = await call(c.regionIds, c.nights, i)
    if (i > WARMUP) c.cold.push(ms)
  }
}
for (let i = 0; i < COUNT; i++) {
  for (const c of cases) c.hot.push(await call(c.regionIds, c.nights, WARMUP + COUNT))
}

console.log(`고정한 조건: ${JSON.stringify(FIXED)}, 예열 ${WARMUP}회 제외\n`)
console.log('| 조건 | 캐시 | 횟수 | p50(ms) | p95(ms) | 최대(ms) |\n|---|---|---:|---:|---:|---:|')
for (const c of cases) {
  for (const [label, v] of [['없음', c.cold], ['있음', c.hot]]) {
    const cells = [50, 95, 100].map((p) => percentile(v, p).toFixed(1))
    console.log(`| ${c.name} | ${label} | ${v.length} | ${cells.join(' | ')} |`)
  }
}
