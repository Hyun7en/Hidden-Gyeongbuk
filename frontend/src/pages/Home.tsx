import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import Container from '../components/Container'
import Card from '../components/Card'
import CardSkeleton from '../components/CardSkeleton'
import { Button, ButtonLink } from '../components/Button'
import { ArrowLeftIcon, ArrowRightIcon } from '../components/Icons'
import Status from '../components/Status'
import { useRegions } from '../hooks/useRegions'
import { errorDescription } from '../lib/errorDescription'
import { heroPhotoOf } from '../lib/heroPhoto'

/**
 * S1 홈 — 지역 카탈로그(ADR-019).
 *
 * 첫 화면은 색면 위의 문구와 버튼, 그 옆의 사진이다. 글은 사진을 기다리지 않는다 — 사진 자리는
 * 크기가 정해져 있어 늦거나 없어도 배치가 그대로다.
 *
 * <b>고정 열 그리드를 쓰지 않는다</b> — 15개 지역을 추천/강조 구획 없이 동등하게 한 줄로
 * 나열한다. 줄은 오른쪽 화면 끝까지 이어져 더 있다는 것을 보여주고, 스와이프나 화살표로 넘긴다.
 */
function Home() {
  const { t } = useTranslation()
  const { regions, loading, error, retry } = useRegions()
  const trackRef = useRef<HTMLDivElement>(null)
  const [heroFailed, setHeroFailed] = useState(false)
  const heroImage = heroPhotoOf(regions)

  function scrollBy(dir: 1 | -1) {
    const el = trackRef.current
    if (!el) return
    // 자유 스크롤이 아니라 카드 묶음 단위로 넘긴다 — 보이는 폭만큼 이동.
    el.scrollBy({ left: dir * el.clientWidth, behavior: 'smooth' })
  }

  return (
    <div className="screen-in @container">
      <section className="hg-band flex flex-col md:flex-row">
        <div className="hg-gutter-left flex min-w-0 flex-1 flex-col items-start justify-between gap-14 pt-12 pr-6 pb-16">
          <h1 className="hg-display">{t('home.heroCopy')}</h1>
          <ButtonLink to="/recommend">
            {t('home.heroCta')}
            <ArrowRightIcon />
          </ButtonLink>
        </div>
        <div className="hg-sleeve hg-sleeve-left h-[420px] min-w-0 md:h-[620px] md:flex-1">
          {heroImage && !heroFailed && (
            <img
              src={heroImage}
              alt=""
              fetchPriority="high"
              className="h-full w-full object-cover"
              onError={() => setHeroFailed(true)}
            />
          )}
        </div>
      </section>

      <section className="py-16 md:pt-22 md:pb-26">
        <Container className="flex items-end justify-between gap-4">
          <h2 className="hg-section-title">
            {t('home.allRegions')} {regions && <span className="font-normal">{regions.length}</span>}
          </h2>
          {!error && (
            <div className="flex gap-1">
              <button type="button" className="hg-icon-btn" aria-label={t('common.a11yPrev')} onClick={() => scrollBy(-1)}>
                <ArrowLeftIcon />
              </button>
              <button type="button" className="hg-icon-btn" aria-label={t('common.a11yNext')} onClick={() => scrollBy(1)}>
                <ArrowRightIcon />
              </button>
            </div>
          )}
        </Container>

        {error ? (
          <Container>
            <Status error title={t('home.regionsError')} description={errorDescription(t, error)}>
              <Button onClick={retry}>{t('common.retry')}</Button>
            </Status>
          </Container>
        ) : (
          // 위아래 여백은 초점 테두리가 스크롤 영역에 잘리지 않게 하려는 것이다.
          <div ref={trackRef} className="hg-hscroll hg-gutter-left mt-7 flex gap-5 overflow-x-auto py-2 pr-6">
            {loading
              ? Array.from({ length: 6 }).map((_, i) => (
                  <div key={i} className="w-[272px] flex-none">
                    <CardSkeleton variant="region" />
                  </div>
                ))
              : regions?.map((r) => (
                  <div key={r.regionId} className="w-[272px] flex-none">
                    <Card
                      variant="region"
                      to={`/regions/${r.regionId}`}
                      title={r.name}
                      titleLocal={r.nameLocal}
                      imageUrl={r.firstImage}
                    />
                  </div>
                ))}
          </div>
        )}
      </section>
    </div>
  )
}

export default Home
