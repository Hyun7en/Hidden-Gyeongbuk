import type { Page } from '@playwright/test'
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

test('코스 지도: 거점이 코스보다 늦게 와도 핀이 한 벌이다', async ({ page }) => {
  let sendHubs = () => {}
  const held = new Promise<void>((resolve) => (sendHubs = resolve))
  await page.route('**/api/hubs**', async (route) => {
    await held
    await route.fallback()
  })
  await page.goto(`/recommend/results?${TRIP}`)
  const pins = page.locator('.hg-map:visible .hg-pin')
  await expect(pins).toHaveText(['1', '2', '3', '4'])

  sendHubs()
  await expect(pins).toHaveText(['', '1', '2', '3', '4'])
})

test('코스 지도: 다른 코스를 고르면 그 코스의 핀만 남는다', async ({ page }) => {
  await page.goto(`/recommend/results?${TRIP}`)
  const pins = page.locator('.hg-map:visible .hg-pin')
  await expect(pins).toHaveText(['', '1', '2', '3', '4'])
  await expect(pins.nth(1)).toHaveAttribute('title', 'Hahoe Folk Village (하회마을)')

  await page.locator('.hg-course:visible').nth(1).click()
  await expect(pins.nth(1)).toHaveAttribute('title', 'Buseoksa Temple')
  await expect(pins).toHaveText(['', '1', '2', '3', '4'])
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

/** 처음 한 번만 복사가 막힌 브라우저. 두 번째부터는 된다. */
async function blockFirstCopy(page: Page) {
  await page.evaluate(() => {
    const write = navigator.clipboard.writeText.bind(navigator.clipboard)
    let blocked = true
    navigator.clipboard.writeText = (text) => {
      if (!blocked) return write(text)
      blocked = false
      return Promise.reject(new DOMException('blocked', 'NotAllowedError'))
    }
  })
}

/** 언어별 문구로 같은 일을 확인한다. */
const GUIDANCE = {
  en: {
    submit: 'Get recommendations', missing: 'Still to choose: ', hub: 'Starting hub', interests: 'Interests', dates: 'Travel dates',
    andong: 'Andong', yeongju: 'Yeongju', history: 'History', normal: /^Normal/, start: /^Start/, end: /^End/, nextMonth: 'Next month',
    results: 'Recommended courses', input: 'Plan a course', retry: 'Try again',
    copy: 'Copy address', copyFailed: "Couldn't copy. Select the address above instead.", copied: 'Copied',
    regions: 'Regions to visit', pace: 'Travel intensity', reload: 'Reload first: ',
    share: 'Share', copyLink: 'Copy link', linkFailed: "Couldn't copy the link. Copy it from the address bar.", linkCopied: 'Copied!',
    emailCopied: 'Copied', more: 'Show more',
    tooMany: 'Too many requests right now. Please wait a moment and try again.',
    offline: 'Check your connection and try again.',
    notFound: "We couldn't find what you're looking for. Check the address or choose again from the list.",
    invalid: "The address or the conditions aren't valid. Please choose again.",
    broken: 'Something went wrong on our side. Please try again in a moment.',
    noCourse: 'No course fits these conditions',
  },
  ko: {
    submit: '추천 받기', missing: '아직 고르지 않은 항목: ', hub: '출발 거점', interests: '관심사', dates: '여행 날짜',
    andong: '안동', yeongju: '영주', history: '역사', normal: /^보통/, start: /^시작일/, end: /^종료일/, nextMonth: '다음 달',
    results: '추천 코스', input: '코스 추천받기', retry: '다시 시도',
    copy: '주소 복사', copyFailed: '복사하지 못했습니다. 위 주소를 직접 선택해 주세요.', copied: '복사됨',
    regions: '가고 싶은 지역', pace: '이동 난이도', reload: '먼저 다시 불러와야 하는 항목: ',
    share: '공유', copyLink: '링크 복사', linkFailed: '링크를 복사하지 못했어요. 주소창의 주소를 복사해 주세요.', linkCopied: '복사됨!',
    emailCopied: '복사됐어요', more: '더 보기',
    tooMany: '요청이 잠시 몰렸습니다. 조금 뒤에 다시 시도해 주세요.',
    offline: '연결을 확인하고 다시 시도해 주세요.',
    notFound: '찾는 내용이 없습니다. 주소를 확인하거나 목록에서 다시 골라 주세요.',
    invalid: '주소나 고른 조건이 올바르지 않습니다. 처음부터 다시 골라 주세요.',
    broken: '서비스에 잠시 문제가 생겼습니다. 조금 뒤에 다시 시도해 주세요.',
    noCourse: '이 조건에 맞는 코스가 없습니다',
  },
}

for (const lang of ['en', 'ko'] as const) {
  const w = GUIDANCE[lang]

  test(`코스 조건: 빠진 항목을 알리고 뒤로가기로 돌아와도 고른 값이 남는다 (${lang})`, async ({ page }) => {
    await page.goto('/')
    await page.getByLabel('Language').selectOption(lang)
    await page.goto('/recommend')
    const button = (name: string | RegExp) => page.getByRole('button', { name, exact: true })
    const missing = page.getByRole('status')
    await expect(missing).toHaveText(`${w.missing}${w.hub}, ${w.interests}, ${w.dates}`)
    await button(w.andong).first().click()
    await expect(missing).toHaveText(`${w.missing}${w.interests}, ${w.dates}`)
    await button(w.history).click()
    await button(w.start).click()
    await button(w.nextMonth).click()
    await button('10').click()
    // 시작일만 고르면 아직 날짜가 빠진 것이다
    await expect(missing).toHaveText(`${w.missing}${w.dates}`)
    await expect(button(w.submit)).toBeDisabled()
    await button('11').click()
    await expect(missing).toHaveCount(0)
    await button(w.yeongju).click()
    await button(w.normal).click()
    const dates = [await button(w.start).innerText(), await button(w.end).innerText()]
    await button(w.submit).click()
    await expect(page.getByRole('heading', { level: 1, name: w.results })).toBeVisible()

    await page.goBack()
    await expect(page.getByRole('heading', { level: 1, name: w.input })).toBeVisible()
    for (const name of [w.yeongju, w.history, w.normal]) await expect(button(name)).toHaveAttribute('aria-pressed', 'true')
    await expect(button(w.andong).first()).toHaveAttribute('aria-pressed', 'true')
    expect([await button(w.start).innerText(), await button(w.end).innerText()]).toEqual(dates)
    await expect(button(w.submit)).toBeEnabled()
    // 고를 때마다 기록이 쌓이면 뒤로가기를 여러 번 눌러야 나간다
    await page.goBack()
    await expect(page).toHaveURL('/')
  })

  test(`오류 화면: 다시 시도를 누르면 내용이 나온다 (${lang})`, async ({ page }) => {
    await page.goto('/')
    await page.getByLabel('Language').selectOption(lang)
    for (const [path, api] of [
      ['/', '/api/regions'],
      ['/regions/1', '/api/regions/1'],
      ['/places', '/api/places'],
      ['/places/1', '/api/places/1'],
      [`/recommend/results?${TRIP}`, '/api/courses/recommend'],
    ]) {
      const isApi = (url: URL) => url.pathname === api
      await page.route(isApi, (route) => route.fulfill({ status: 500, json: {} }))
      await page.goto(path)
      const retry = page.getByRole('alert').getByRole('button', { name: w.retry })
      await expect(retry).toBeVisible()
      // 다시 눌러도 실패하면 버튼이 남는다
      const failed = page.waitForResponse((response) => isApi(new URL(response.url())))
      await retry.click()
      await failed
      await expect(retry).toBeVisible()
      await page.unroute(isApi)
      await retry.click()
      const [, heading] = SCREENS.find(([screen]) => screen === path)!
      await expect(page.getByRole('heading', { name: heading[lang] }).locator('visible=true').first()).toBeVisible()
      await expect(page.getByRole('alert')).toHaveCount(0)
    }
  })

  test(`오류 화면: 원인에 맞게 안내하고 서버의 문구는 그대로 보여 주지 않는다 (${lang})`, async ({ page }) => {
    await page.goto('/')
    await page.getByLabel('Language').selectOption(lang)
    const isApi = (url: URL) => url.pathname.startsWith('/api/')
    const fromServer = '서버가 보낸 문구'
    const failWith = (status: number, code?: string) =>
      page.route(isApi, (route) =>
        // 코드가 없는 것은 우리 처리기를 거치지 않은 오류다
        route.fulfill({ status, json: code ? { error: { code, message: fromServer } } : { error: fromServer } }),
      )
    const results = `/recommend/results?${TRIP}`
    for (const [path, fail, text] of [
      ['/places/999', () => failWith(404, 'NOT_FOUND'), w.notFound],
      ['/regions/999', () => failWith(404), w.notFound],
      ['/places', () => failWith(400, 'INVALID_PARAM'), w.invalid],
      [results, () => failWith(400, 'INVALID_PARAM'), w.invalid],
      [results, () => failWith(422, 'NO_COURSE_FOUND'), w.noCourse],
      [results, () => failWith(500, 'INTERNAL_ERROR'), w.broken],
      ['/recommend', () => failWith(503), w.broken],
      ['/', () => failWith(500, 'INTERNAL_ERROR'), w.broken],
      ['/places/1', () => page.route(isApi, (route) => route.abort()), w.offline],
      [results, () => page.route(isApi, (route) => route.abort()), w.offline],
    ] as const) {
      await fail()
      await page.goto(path)
      const main = page.locator('main')
      await expect(main.getByText(text).first()).toBeVisible()
      await expect(main).not.toContainText(fromServer)
      if (text !== w.offline) await expect(main).not.toContainText(w.offline)
      if (lang === 'en') await expect(main).not.toContainText(/[가-힣]/)
      await page.unroute(isApi)
    }
  })

  test(`요청이 몰려 거절되면 잠시 뒤 다시 시도하라고 알린다 (${lang})`, async ({ page }) => {
    await page.goto('/')
    await page.getByLabel('Language').selectOption(lang)
    const isApi = (url: URL) => url.pathname.startsWith('/api/')
    // 본문은 우리 형식이 아닐 수 있다
    const refuse = () =>
      page.route(isApi, (route) => route.fulfill({ status: 429, contentType: 'text/html', body: '<h1>429</h1>' }))
    await refuse()
    for (const [path, count] of [
      ['/', 1],
      ['/regions/1', 1],
      ['/places', 1],
      ['/places/1', 1],
      ['/recommend', 4],
      [`/recommend/results?${TRIP}`, 1],
    ] as const) {
      await page.goto(path)
      const alert = page.getByRole('alert')
      await expect(alert.filter({ hasText: w.tooMany })).toHaveCount(count)
      await expect(alert).toHaveCount(count)
      await expect(alert.first().getByRole('button', { name: w.retry })).toBeVisible()
    }
    await page.unroute(isApi)
    await page.getByRole('button', { name: w.retry }).click()
    await expect(page.locator('.hg-course:visible').first()).toBeVisible()

    // 이어 보기만 거절되면 받은 목록은 그대로 둔다
    await page.goto('/places')
    await expect(page.locator('.hg-card')).toHaveCount(20)
    await refuse()
    await page.getByRole('button', { name: w.more }).click()
    await expect(page.getByRole('alert')).toHaveText(w.tooMany)
    await expect(page.locator('.hg-card')).toHaveCount(20)
    await page.unroute(isApi)
    await page.getByRole('button', { name: w.more }).click()
    await expect(page.locator('.hg-card')).toHaveCount(TOTAL_PLACES)
    await expect(page.getByRole('alert')).toHaveCount(0)
  })

  test(`관광지 상세: 주소 복사가 실패하면 알린다 (${lang})`, async ({ page }) => {
    await page.goto('/')
    await page.getByLabel('Language').selectOption(lang)
    await page.setViewportSize({ width: 320, height: 700 })
    await page.goto('/places/1')
    const copy = page.getByRole('button', { name: w.copy })
    await expect(copy).toBeVisible()
    await blockFirstCopy(page)
    await copy.click()
    const notice = page.getByRole('status')
    await expect(notice).toHaveText(w.copyFailed)
    // 색면 안에 있어야 한다. 넘치면 다음 내용과 겹친다
    const box = (await notice.boundingBox())!
    const band = (await page.locator('main .hg-band').boundingBox())!
    expect(box.y + box.height).toBeLessThanOrEqual(band.y + band.height)
    await copy.click()
    await expect(notice).toHaveText(w.copied)
    // 한 줄이면 나타나고 사라질 때 화면이 밀리지 않는다
    const bandHeight = async () => (await page.locator('main .hg-band').boundingBox())!.height
    const shown = await bandHeight()
    await expect(notice).toHaveCount(0)
    expect(await bandHeight()).toBeCloseTo(shown, 1)
  })

  test(`코스 조건: 목록을 받지 못하면 알리고 다시 시도해도 고른 값이 남는다 (${lang})`, async ({ page }) => {
    await page.goto('/')
    await page.getByLabel('Language').selectOption(lang)
    const isHubs = (url: URL) => url.pathname === '/api/hubs'
    const isRegions = (url: URL) => url.pathname === '/api/regions'
    const isOptions = (url: URL) => url.pathname === '/api/meta/options'
    for (const isApi of [isHubs, isRegions, isOptions]) {
      await page.route(isApi, (route) => route.fulfill({ status: 500, json: {} }))
    }
    await page.setViewportSize({ width: 320, height: 700 })
    await page.goto('/recommend')
    const field = (name: string) =>
      page.locator('section').filter({ has: page.getByRole('heading', { level: 2, name }) })
    const button = (name: string | RegExp) => page.getByRole('button', { name, exact: true })
    const retry = (name: string) => field(name).getByRole('alert').getByRole('button', { name: w.retry })
    const guide = page.getByRole('status').locator('p')
    for (const name of [w.hub, w.regions, w.interests, w.pace]) await expect(retry(name)).toBeVisible()
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0)
    // 고를 수 없는 항목은 고르라고 하지 않는다
    await expect(guide).toHaveText([`${w.reload}${w.hub}, ${w.interests}`, `${w.missing}${w.dates}`])

    await button(w.start).click()
    await button(w.nextMonth).click()
    await button('10').click()
    await button('11').click()
    const dates = [await button(w.start).innerText(), await button(w.end).innerText()]
    await expect(guide).toHaveText([`${w.reload}${w.hub}, ${w.interests}`])
    await expect(button(w.submit)).toBeDisabled()

    // 다시 눌러도 실패하면 안내가 남는다
    const failed = page.waitForResponse((response) => isOptions(new URL(response.url())))
    await retry(w.interests).click()
    await failed
    await expect(retry(w.interests)).toBeVisible()

    await page.unroute(isHubs)
    await retry(w.hub).click()
    await field(w.hub).getByRole('button', { name: w.andong }).click()
    await page.unroute(isRegions)
    await retry(w.regions).click()
    await button(w.yeongju).click()
    await expect(guide).toHaveText([`${w.reload}${w.interests}`])
    await page.unroute(isOptions)
    await retry(w.interests).click()
    await expect(guide).toHaveText([`${w.missing}${w.interests}`])
    await button(w.history).click()
    await button(w.normal).click()

    await expect(page.getByRole('alert')).toHaveCount(0)
    await expect(guide).toHaveCount(0)
    await expect(field(w.hub).getByRole('button', { name: w.andong })).toHaveAttribute('aria-pressed', 'true')
    await expect(button(w.yeongju)).toHaveAttribute('aria-pressed', 'true')
    expect([await button(w.start).innerText(), await button(w.end).innerText()]).toEqual(dates)
    await button(w.submit).click()
    await expect(page.getByRole('heading', { level: 1, name: w.results })).toBeVisible()
  })

  test(`공유와 문의: 복사가 실패하면 알린다 (${lang})`, async ({ page }) => {
    await page.goto('/')
    await page.getByLabel('Language').selectOption(lang)
    const notice = page.getByRole('status')

    await page.goto(`/recommend/results?${TRIP}`)
    const share = page.getByRole('button', { name: w.share, exact: true }).locator('visible=true')
    await expect(share).toBeVisible()
    await blockFirstCopy(page)
    await share.click()
    await page.getByRole('button', { name: w.copyLink }).click()
    await expect(notice).toHaveText(w.linkFailed)
    // 공유를 다시 열면 안내가 사라지고, 이번에는 복사된다
    await share.click()
    await expect(notice).toHaveCount(0)
    await page.getByRole('button', { name: w.copyLink }).click()
    await expect(notice).toHaveText(w.linkCopied)

    // 인스타그램도 링크를 복사한다. 안내는 바깥을 누르면 사라진다
    await page.reload()
    await blockFirstCopy(page)
    await share.click()
    await page.getByRole('button', { name: lang === 'ko' ? '인스타그램' : 'Instagram' }).click()
    await expect(notice).toHaveText(w.linkFailed)
    await page.getByRole('heading', { level: 1 }).click()
    await expect(notice).toHaveCount(0)

    await page.setViewportSize({ width: 320, height: 700 })
    await page.goto('/contact')
    const copy = page.getByRole('button', { name: w.copy })
    await expect(copy).toBeVisible()
    await blockFirstCopy(page)
    await copy.click()
    await expect(notice).toHaveText(w.copyFailed)
    const box = (await notice.boundingBox())!
    const band = (await page.locator('main .hg-band').boundingBox())!
    expect(box.y + box.height).toBeLessThanOrEqual(band.y + band.height)
    await copy.click()
    await expect(notice).toHaveText(w.emailCopied)
  })
}
