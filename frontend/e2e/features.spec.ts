import { expect, test, TOTAL_PLACES, type Lang } from './fixtures.ts'

test('관광지 탐색: 종류와 검색으로 좁히고 더 보기로 이어 본다', async ({ page }) => {
  await page.goto('/places')
  const cards = page.locator('.hg-card')
  await expect(cards).toHaveCount(20)
  await page.getByRole('button', { name: 'Show more' }).click()
  await expect(cards).toHaveCount(TOTAL_PLACES)
  await expect(page.getByText("You've seen all places")).toBeVisible()

  await page.getByRole('button', { name: 'Stays' }).click()
  await expect(page.getByRole('button', { name: 'Stays' })).toHaveAttribute('aria-pressed', 'true')
  await expect(cards).toHaveCount(5)
  await expect(cards.first()).toContainText('Stays, Andong')

  // 고른 종류에 없는 이름을 찾으면 빈 화면이고, 지우면 처음으로 돌아온다
  const search = page.getByRole('searchbox')
  await search.fill('buseoksa')
  await expect(page.getByRole('heading', { name: 'No places match your filters.' })).toBeVisible()
  await page.getByRole('button', { name: 'Clear search' }).click()
  await expect(search).toHaveValue('')
  await expect(cards).toHaveCount(20)

  await search.fill('buseoksa')
  await expect(cards).toHaveCount(5)
  await cards.first().click()
  await expect(page.getByRole('heading', { level: 1, name: 'Buseoksa Temple' })).toBeVisible()
})

const TRIP = 'hub=1&startDate=2099-04-10&endDate=2099-04-11&difficulty=NORMAL&interests=HS'

const SCREENS: [string, Record<Lang, string>][] = [
  ['/', { en: 'All regions', ko: '지역 전체' }],
  ['/regions/1', { en: 'Highlights', ko: '대표 관광지' }],
  ['/places', { en: 'Browse Places', ko: '관광지 둘러보기' }],
  ['/places/1', { en: 'Nearby', ko: '주변 장소' }],
  ['/recommend', { en: 'Interests', ko: '관심사' }],
  [`/recommend/results?${TRIP}`, { en: 'Day 1', ko: '1일차' }],
  ['/about', { en: 'What we value', ko: '핵심 가치' }],
]

for (const [from, to] of [['en', 'ko'], ['ko', 'en']] as const) {
  test(`국문·영문 전환: ${to}로 바꾸면 화면 문구와 API의 lang이 함께 바뀐다`, async ({ page }) => {
    await page.goto('/')
    await page.getByLabel('Language').selectOption(from)
    await page.getByLabel('Language').selectOption(to)
    await expect(page.locator('html')).toHaveAttribute('lang', to)
    await page.waitForLoadState('networkidle')

    const asked = new Set<string | null>()
    page.on('request', (request) => {
      const url = new URL(request.url())
      // 지원 언어 목록만 언어와 무관하다
      if (url.pathname.startsWith('/api/') && url.pathname !== '/api/meta/languages') {
        asked.add(url.searchParams.get('lang'))
      }
    })
    for (const [path, heading] of SCREENS) {
      await page.goto(path)
      await expect(page.getByRole('heading', { name: heading[to] }).locator('visible=true').first()).toBeVisible()
      await page.waitForLoadState('networkidle')
    }
    expect([...asked]).toEqual([to])
  })
}

test('이동 지원: 코스 길찾기와 공유', async ({ page }) => {
  await page.goto(`/recommend/results?${TRIP}`)
  // 마지막 장소가 목적지이고 앞의 장소를 차례로 들른다
  const route = new URL((await page.getByRole('link', { name: 'Open in maps' }).locator('visible=true').getAttribute('href'))!)
  expect(route.searchParams.get('destination')).toBe('36.54,128.54')
  expect(route.searchParams.get('waypoints')).toBe('36.51,128.51|36.52,128.52|36.53,128.53')

  await page.getByRole('button', { name: 'Share', exact: true }).locator('visible=true').click()
  await expect(page.getByRole('button', { name: 'KakaoTalk' })).toBeVisible()
  await page.getByRole('button', { name: 'Copy link' }).click()
  await expect(page.getByText('Copied!')).toBeVisible()
  const shared = await page.evaluate(() => navigator.clipboard.readText())
  expect(shared).toBe(page.url())

  // 받은 사람이 열어도 같은 코스가 나온다
  await page.goto(shared)
  await expect(page.locator('.hg-stop:visible')).toHaveCount(4)
})

const NO_FESTIVAL = 'No festivals with confirmed dates in these areas take place during your trip.'

test('축제 반영: 여행 기간에 축제가 없으면 코스 위에 알린다', async ({ page }) => {
  await page.goto(`/recommend/results?${TRIP}`)
  const notice = page.getByText(NO_FESTIVAL)
  await expect(notice).toBeVisible()
  // 휴대폰의 목록은 안내가 없을 때만 위로 당겨 붙인다. 안내가 있으면 떨어져 있어야 한다
  const { y, height } = (await notice.boundingBox())!
  const list = (await page.locator('.hg-course:visible').first().boundingBox())!
  expect(list.y - (y + height)).toBeGreaterThanOrEqual(24)
})

test('축제 반영: 코스에 담긴 축제의 기간을 상세에서 확인한다', async ({ page }) => {
  await page.goto('/recommend/results?hub=1&startDate=2027-09-25&endDate=2027-09-26&difficulty=NORMAL&interests=EV')
  const festival = page.locator('.hg-stop:visible', { hasText: 'Andong Mask Dance Festival' })
  await expect(festival).toBeVisible()
  await expect(page.getByText(NO_FESTIVAL)).toHaveCount(0)
  await festival.click()
  await expect(page.getByText('Festival dates')).toBeVisible()
  await expect(page.getByText('Sep 24 – Oct 3, 2027')).toBeVisible()
})

test('푸터의 사진 출처: 언어에 맞는 문구가 나오고 좁은 화면에서도 넘치지 않는다', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 700 })
  await page.goto('/')
  const footer = page.getByRole('contentinfo')
  for (const [lang, credit, license] of [
    ['en', 'Photos: TourAPI (KOGL Type 1 and 3)', 'KOGL Type 1 and 3'],
    ['ko', '사진 출처: TourAPI (공공누리 제1·3유형)', '공공누리 제1·3유형'],
  ]) {
    await page.getByLabel('Language').selectOption(lang)
    await expect(footer.getByText(credit)).toBeVisible()
    for (const [name, href] of [
      ['TourAPI', 'https://api.visitkorea.or.kr/'],
      [license, 'https://www.kogl.or.kr/info/license.do'],
    ]) {
      const link = footer.getByRole('link', { name, exact: true })
      await expect(link).toHaveAttribute('href', href)
      const box = (await link.boundingBox())!
      expect(Math.min(box.width, box.height)).toBeGreaterThanOrEqual(44)
    }
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0)
  }
})
