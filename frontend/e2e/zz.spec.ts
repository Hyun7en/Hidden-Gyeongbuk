import type { Locator, Page } from '@playwright/test'
import { expect, test, TOTAL_PLACES } from './fixtures.ts'

const TRIP = 'hub=1&startDate=2099-04-10&endDate=2099-04-11&difficulty=NORMAL&interests=HS'

const scrollY = (page: Page) => page.evaluate(() => Math.round(window.scrollY))

/** 눌러야 할 것이 보이게 내린다. 내려가 있지 않으면 확인하는 뜻이 없다. */
async function scrollTo(page: Page, target: Locator) {
  await target.evaluate((el) => el.scrollIntoView({ block: 'center' }))
  await expect.poll(() => scrollY(page)).toBeGreaterThan(50)
  return scrollY(page)
}

/** 화면이 다 그려진 뒤에도 그 위치인지 본다. */
async function expectAt(page: Page, y: number) {
  await page.waitForLoadState('networkidle')
  await expect.poll(() => scrollY(page)).toBe(y)
}

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => addEventListener('click', (e) => { const p = JSON.parse(sessionStorage.c ?? '[]'); p.push([(e.target as HTMLElement).closest('a,button')?.className, Math.round(scrollY)]); sessionStorage.c = JSON.stringify(p) }, true))
  if (process.env.SLOW) await page.route(new RegExp(process.env.SLOW), async (route) => {
    await new Promise((done) => setTimeout(done, Number(process.env.MS)))
    await route.fallback()
  })
  const cdp = await page.context().newCDPSession(page)
  await cdp.send('Emulation.setCPUThrottlingRate', { rate: Number(process.env.RATE ?? 1) })
  // 실제처럼 응답이 조금 늦게 온다. 그동안 화면이 짧아 브라우저만으로는 보던 위치로 돌아가지 못한다.
  await page.route('**/api/**', async (route) => {
    await new Promise((done) => setTimeout(done, 100))
    await route.fallback()
  })
})

test('화면 이동: 목록에서 상세로 가면 맨 위에서 시작하고 뒤로 오면 보던 위치다', async ({ page }) => {
  await page.goto('/places')
  const card = page.locator('.hg-card').nth(17)
  const inList = await scrollTo(page, card)
  await card.click()
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await expectAt(page, 0)

  // 같은 상세 화면이라도 다른 장소면 다른 화면이다
  const nearby = page.locator('.hg-card').last()
  const inDetail = await scrollTo(page, nearby)
  await nearby.click()
  await expect(page.getByRole('heading', { level: 1, name: 'Buseoksa Temple' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await expectAt(page, 0)

  await page.goBack()
  await expectAt(page, inDetail)
  await page.goBack()
  await expect(card).toBeVisible()
  await expectAt(page, inList)
  await page.goForward()
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await expectAt(page, inDetail)
})

test('화면 이동: 뒤로 온 뒤 직접 움직이면 다시 끌어오지 않는다', async ({ page }) => {
  await page.goto('/places')
  const card = page.locator('.hg-card').nth(17)
  const inList = await scrollTo(page, card)
  await card.click()
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await page.goBack()
  await expect(page.getByRole('heading', { level: 1, name: 'Browse Places' })).toBeVisible()
  await page.mouse.wheel(0, -100)
  await expect(card).toBeVisible()
  await page.waitForLoadState('networkidle')
  expect(await scrollY(page)).toBeLessThan(inList)
})

test('화면 이동: 조건에서 결과로 가면 맨 위에서 시작하고 뒤로 오면 보던 위치다', async ({ page }) => {
  await page.goto(`/recommend?${TRIP}`)
  const submit = page.getByRole('button', { name: 'Get recommendations' })
  await expect(submit).toBeEnabled()
  await page.waitForLoadState('networkidle')
  const inInput = await scrollTo(page, submit)
  await submit.click()
  const stop = page.locator('.hg-stop:visible').last()
  await expect(stop).toBeVisible()
  await expectAt(page, 0)

  const inResults = await scrollTo(page, stop)
  await stop.click()
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await expectAt(page, 0)

  await page.goBack()
  await expect(stop).toBeVisible()
  await page.waitForTimeout(1500)
  console.log('RESULT expected', inResults, 'back', await scrollY(page), 'clicks', await page.evaluate(() => sessionStorage.c))
  await expectAt(page, inResults)
  await page.goBack()
  await expect(submit).toBeEnabled()
  await expectAt(page, inInput)
})

test('같은 화면: 종류, 검색, 더 보기, 언어를 바꿔도 위치가 그대로다', async ({ page }) => {
  await page.goto('/places')
  const cards = page.locator('.hg-card')
  await expect(cards).toHaveCount(20)
  await page.evaluate(() => window.scrollTo(0, 100))
  await page.getByRole('button', { name: 'History' }).click()
  await expect(cards).toHaveCount(10)
  await expectAt(page, 100)
  await page.getByRole('searchbox').fill('buseoksa')
  await expect(cards).toHaveCount(5)
  await expectAt(page, 100)
  await page.getByRole('searchbox').fill('')
  await page.getByRole('button', { name: 'All', exact: true }).click()
  await expect(cards).toHaveCount(20)
  await page.getByLabel('Language').selectOption('ko')
  await expect(page.getByRole('heading', { level: 1, name: '관광지 둘러보기' })).toBeVisible()
  await expectAt(page, 100)

  const more = page.getByRole('button', { name: '더 보기' })
  const y = await scrollTo(page, more)
  await more.click()
  await expect(cards).toHaveCount(TOTAL_PLACES)
  await expectAt(page, y)
})

test('같은 화면: 다른 코스를 펼쳐도 위치가 그대로다', async ({ page }) => {
  await page.goto(`/recommend/results?${TRIP}`)
  const second = page.locator('.hg-course:visible').nth(1)
  await expect(second).toBeVisible()
  await page.waitForLoadState('networkidle')
  await page.evaluate(() => window.scrollTo(0, 100))
  // click()은 화면을 움직일 수 있어 브라우저의 클릭을 바로 부른다
  await second.evaluate((el: HTMLElement) => el.click())
  await expect(page).toHaveURL(/\/recommend\/results\/2\?/)
  await expectAt(page, 100)
})

test('약관의 목차는 고른 곳으로 가고, 다른 화면에 다녀와도 그 자리다', async ({ page }) => {
  await page.goto('/terms')
  await page.locator('a[href="#sec-3"]').click()
  await expect(page).toHaveURL(/#sec-3$/)
  await expect(page.locator('#sec-3')).toBeInViewport()
  const y = await scrollY(page)
  expect(y).toBeGreaterThan(50)
  await page.getByRole('contentinfo').getByRole('link', { name: 'About' }).click()
  await expect(page.getByRole('heading', { name: 'What we value' })).toBeVisible()
  await expectAt(page, 0)
  await page.goBack()
  // 푸터를 누르느라 내려간 자리다
  await expect.poll(() => scrollY(page)).toBeGreaterThan(y)
})
