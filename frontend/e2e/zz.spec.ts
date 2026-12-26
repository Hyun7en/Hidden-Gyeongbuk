import type { Locator, Page } from '@playwright/test'
import { expect, test, TOTAL_PLACES } from './fixtures.ts'

const TRIP = 'hub=1&startDate=2099-04-10&endDate=2099-04-11&difficulty=NORMAL&interests=HS'

const scrollY = (page: Page) => page.evaluate(() => Math.round(window.scrollY))

/**
 * 화면을 내려 누르고, 누른 순간의 위치를 돌려준다. click()은 화면이 나타나는 움직임이 끝나기 전이면
 * 스스로 화면을 옮겨 다시 누르므로, 미리 재 둔 위치와 어긋날 수 있다.
 */
async function clickBelow(target: Locator) {
  const y = await target.evaluate(async (el: HTMLElement) => {
    el.scrollIntoView({ block: 'center' })
    // 스크롤 이벤트는 다음 프레임에 온다
    await new Promise((done) => requestAnimationFrame(() => requestAnimationFrame(done)))
    const at = Math.round(window.scrollY)
    el.click()
    return at
  })
  // 내려가 있지 않으면 확인하는 뜻이 없다
  expect(y).toBeGreaterThan(50)
  return y
}

/** 부르기 전에 새 화면의 내용이 다 왔는지 먼저 기다린다. networkidle은 화면 안의 이동을 기다려 주지 않는다. */
async function expectAt(page: Page, y: number) {
  await expect.poll(() => scrollY(page)).toBe(y)
}

test.beforeEach(async ({ page }) => {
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
  const inList = await clickBelow(card)
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await expectAt(page, 0)

  // 같은 상세 화면이라도 다른 장소면 다른 화면이다
  const nearby = page.locator('.hg-card').last()
  const inDetail = await clickBelow(nearby)
  await expect(page.getByRole('heading', { level: 1, name: 'Buseoksa Temple' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await expectAt(page, 0)

  await page.goBack()
  await expect(page.getByRole('heading', { level: 1, name: 'Sobaeksan National Park' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await expectAt(page, inDetail)
  await page.goBack()
  await expect(card).toBeVisible()
  await expectAt(page, inList)
  await page.goForward()
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await expectAt(page, inDetail)
})

test('화면 이동: 돌아온 화면을 다 받기 전에 다시 떠나도 보던 위치를 잊지 않는다', async ({ page }) => {
  await page.goto('/places')
  const card = page.locator('.hg-card').nth(17)
  const inList = await clickBelow(card)
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await page.goBack()
  await page.goForward()
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await page.goBack()
  await expect(card).toBeVisible()
  await expectAt(page, inList)
})

test('화면 이동: 뒤로 온 뒤 직접 움직이면 다시 끌어오지 않는다', async ({ page }) => {
  await page.goto('/places')
  const card = page.locator('.hg-card').nth(17)
  const inList = await clickBelow(card)
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await page.goBack()
  await expect(page.getByRole('heading', { level: 1, name: 'Browse Places' })).toBeVisible()
  await page.mouse.wheel(0, -100)
  await expect(card).toBeVisible()
  expect(await scrollY(page)).toBeLessThan(inList)
})

test('화면 이동: 조건에서 결과로 가면 맨 위에서 시작하고 뒤로 오면 보던 위치다', async ({ page }) => {
  await page.goto(`/recommend?${TRIP}`)
  const submit = page.getByRole('button', { name: 'Get recommendations' })
  await expect(submit).toBeEnabled()
  await page.waitForLoadState('networkidle')
  const inInput = await clickBelow(submit)
  const stop = page.locator('.hg-stop:visible').last()
  await expect(stop).toBeVisible()
  await expectAt(page, 0)

  const inResults = await clickBelow(stop)
  await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
  await expectAt(page, 0)

  await page.goBack()
  await expect(stop).toBeVisible()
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
  const y = await clickBelow(more)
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
