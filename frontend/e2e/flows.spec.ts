import type { Locator, Page } from '@playwright/test'
import { ADDRESS_KO, expect, test } from './fixtures.ts'

/** 어느 화면에서든 가로로 넘치지 않아야 한다. */
async function expectFits(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(0)
}

/** 다음 달 10일과 11일. 언제 돌려도 앞으로 올 날짜다. */
async function pickDates(page: Page, press: (target: Locator) => Promise<void>) {
  await press(page.getByRole('button', { name: /^Start/ }))
  await press(page.getByRole('button', { name: 'Next month' }))
  await press(page.getByRole('button', { name: '10', exact: true }))
  await press(page.getByRole('button', { name: '11', exact: true }))
}

/** 마우스 없이 Tab으로 찾아가 Enter로 누른다. */
async function pressByKeyboard(page: Page, target: Locator) {
  await expect(target).toBeVisible()
  for (let i = 0; i < 80; i += 1) {
    if (await target.evaluate((el) => el === document.activeElement)) {
      await page.keyboard.press('Enter')
      return
    }
    await page.keyboard.press('Tab')
  }
  throw new Error(`Tab으로 닿지 않는다: ${target}`)
}

const INPUTS = ['mouse', 'keyboard'] as const

for (const input of INPUTS) {
  test(`홈에서 코스를 추천받아 장소 상세까지 간다 (${input})`, async ({ page }) => {
    const press = (target: Locator) => (input === 'mouse' ? target.click() : pressByKeyboard(page, target))
    await page.goto('/')
    await expectFits(page)
    await press(page.getByRole('link', { name: 'Get a course' }))

    await expect(page.getByRole('heading', { level: 1, name: 'Plan a course' })).toBeVisible()
    const submit = page.getByRole('button', { name: 'Get recommendations' })
    await expect(submit).toBeDisabled()
    await press(page.getByRole('button', { name: 'Andong' }).first())
    await press(page.getByRole('button', { name: 'Yeongju' }))
    await press(page.getByRole('button', { name: 'History' }))
    await press(page.getByRole('button', { name: 'Festivals & Events' }))
    await pickDates(page, press)
    await press(page.getByRole('button', { name: 'Normal' }))
    await expectFits(page)
    const request = page.waitForRequest('**/api/courses/recommend**')
    await press(submit)

    expect((await request).postDataJSON()).toMatchObject({
      hubId: 1,
      regionIds: [2],
      interests: ['HS', 'EV'],
      difficulty: 'NORMAL',
      startDate: expect.stringMatching(/-10$/),
      endDate: expect.stringMatching(/-11$/),
    })
    await expect(page.getByRole('heading', { level: 1, name: 'Recommended courses' })).toBeVisible()
    // 서버가 준 추천 순서를 그대로 보여준다
    await expect(page.locator('.hg-course:visible .hg-km')).toHaveText([/42\.5/, /18\.3/])
    // 일정 번호는 여행 전체에서 이어지고 지도의 핀 번호와 같다
    await expect(page.locator('.hg-stop:visible > b')).toHaveText(['1', '2', '3', '4'])
    await expect(page.locator('.hg-map:visible .hg-pin:not(.hg-pin-hub)')).toHaveText(['1', '2', '3', '4'])
    await expect(page.locator('.hg-map:visible .hg-pin-day2')).toHaveText(['3', '4'])
    await expect(page.locator('.hg-lodging:visible')).toHaveText('LodgingKase Hotel (formerly Andong Kase)케이스호텔((주)안동케이스)')
    await expect(page.locator('.hg-stop:visible').first()).toHaveText('1Hahoe Folk Village하회마을')
    await expectFits(page)
    const results = page.url()
    await press(page.locator('.hg-stop:visible').first())

    await expect(page.getByRole('heading', { level: 1, name: 'Hahoe Folk Village' })).toBeVisible()
    await expect(page.getByText('하회마을', { exact: true })).toBeVisible()
    await expect(page.getByRole('link', { name: 'Kakao Map' })).toHaveAttribute('href', /map\.kakao\.com\/link\/to/)
    await expect(page.getByRole('link', { name: 'Google Maps' })).toHaveAttribute('href', /destination=36\.51,128\.51/)
    await press(page.getByRole('button', { name: 'Copy address' }))
    await expect(page.getByRole('status')).toHaveText('Copied')
    expect(await page.evaluate(() => navigator.clipboard.readText())).toBe(ADDRESS_KO)
    await expectFits(page)

    await page.goBack()
    await expect(page).toHaveURL(results)
    await expect(page.locator('.hg-stop:visible')).toHaveCount(4)
  })

  test(`홈에서 지역을 골라 장소를 둘러본다 (${input})`, async ({ page }) => {
    const press = (target: Locator) => (input === 'mouse' ? target.click() : pressByKeyboard(page, target))
    await page.goto('/')
    await press(page.getByRole('link', { name: 'Andong 안동' }))

    await expect(page.getByRole('heading', { level: 1, name: 'Andong' })).toBeVisible()
    await expectFits(page)
    await press(page.getByRole('link', { name: 'See all places' }))

    await expect(page.getByRole('heading', { level: 1, name: 'Places in Andong' })).toBeVisible()
    await press(page.getByRole('button', { name: 'All regions' }))
    const cards = page.locator('.hg-card')
    await expect(page.getByText('20 of 25 places')).toBeVisible()
    await expect(cards.first()).toContainText('History, Andong')
    await press(page.getByRole('button', { name: 'Show more' }))
    await expect(cards).toHaveCount(25)
    await press(page.getByRole('button', { name: 'Festivals & Events' }))
    await expect(cards).toHaveCount(5)
    await expectFits(page)
    await press(cards.first())

    // 축제는 열리는 기간을 보여준다
    await expect(page.getByRole('heading', { level: 1, name: 'Andong Mask Dance Festival' })).toBeVisible()
    await expect(page.getByText('Sep 24 – Oct 3, 2027')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Nearby' })).toBeVisible()
    await expectFits(page)
  })
}

test('한국어로 바꾸면 화면을 옮겨도 한국어이고 이름이 두 번 나오지 않는다', async ({ page }) => {
  await page.goto('/')
  await page.getByLabel('Language').selectOption('ko')
  await expect(page.getByRole('heading', { level: 1 })).toContainText('경북')
  await page.getByRole('link', { name: '안동', exact: true }).click()
  await expect(page.getByRole('heading', { level: 1, name: '안동' })).toBeVisible()
  await expectFits(page)
  await page.goto('/places/1')
  await expect(page.getByRole('heading', { level: 1, name: '하회마을' })).toBeVisible()
  await expect(page.getByText('하회마을', { exact: true })).toHaveCount(1)
  await expect(page.locator('html')).toHaveAttribute('lang', 'ko')
  await expectFits(page)

  await page.getByLabel('Language').selectOption('en')
  await expect(page.getByRole('heading', { level: 1, name: 'Hahoe Folk Village' })).toBeVisible()
})

test('없는 주소는 404 화면을 보여준다', async ({ page }) => {
  await page.goto('/no-such-page')
  await expect(page.getByRole('heading', { level: 1, name: 'Page not found' })).toBeVisible()
  await expectFits(page)
  await page.getByRole('link', { name: 'Browse places' }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Browse Places' })).toBeVisible()
})
