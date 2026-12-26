import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { fetchLanguages, searchPlaces } from '../api/client'
import { ButtonLink } from '../components/Button'
import Container from '../components/Container'
import { ArrowRightIcon } from '../components/Icons'
import RegionPhoto from '../components/RegionPhoto'
import { useLanguage } from '../context/LanguageContext'
import { useRegions } from '../hooks/useRegions'

/**
 * S7 소개. 본문은 정적이고 커버리지 숫자만 API에서 파생한다.
 *
 * 전용 집계 API를 두지 않는다 — 지역 수는 목록 길이, 장소 수는 검색의 `totalElements`,
 * 언어 수는 지원 언어 목록 길이로 나온다(화면 설계서 S7 데이터 바인딩). 숫자 세 개를 위해
 * 엔드포인트를 만들 이유가 없다.
 *
 * <b>집계가 실패하면 이 섹션만 숨긴다</b> — 페이지 전체를 막지 않고, 근거 없는 수를 대신
 * 박아두지도 않는다(S7 엣지 케이스).
 */
interface Coverage {
  places: number
  languages: number
}

function About() {
  const { t } = useTranslation()
  const { lang } = useLanguage()
  const { regions } = useRegions()
  const [coverage, setCoverage] = useState<Coverage | null>(null)

  useEffect(() => {
    let cancelled = false
    // size=1로 첫 페이지만 받아 totalElements만 쓴다 — 전체 목록이 필요하지 않다.
    Promise.all([searchPlaces({ page: 0, size: 1 }, lang), fetchLanguages()])
      .then(([places, langs]) => {
        if (cancelled) return
        setCoverage({ places: places.totalElements, languages: langs.languages.length })
      })
      .catch(() => undefined)
    return () => {
      cancelled = true
    }
  }, [lang])
  const values = [
    { title: t('about.value1'), desc: t('about.value1Desc') },
    { title: t('about.value2'), desc: t('about.value2Desc') },
    { title: t('about.value3'), desc: t('about.value3Desc') },
  ]

  return (
    <div className="screen-in @container">
      <Container className="pt-7 pb-14">
        <h1 className="hg-display max-w-[10.5em] text-balance">{t('about.tagline')}</h1>
      </Container>

      <section className="hg-band flex flex-col lg:flex-row lg:items-stretch">
        <RegionPhoto
          regions={regions}
          className="hg-sleeve-right h-[clamp(320px,46vw,660px)] lg:h-auto lg:min-h-[clamp(320px,46vw,660px)] lg:flex-1"
        />
        <div className="hg-gutter-right flex min-w-0 flex-1 flex-col items-start justify-center gap-[18px] py-14 pl-[clamp(24px,5vw,72px)] text-lg">
          <h2 className="mb-1.5 text-[30px] leading-[1.15] font-bold tracking-[-0.03em]">{t('about.whyTitle')}</h2>
          <p>{t('about.why1')}</p>
          <p>{t('about.why2')}</p>
          <p>{t('about.why3')}</p>
          <ButtonLink to="/" className="mt-3.5">
            {t('about.cta')}
            <ArrowRightIcon />
          </ButtonLink>
        </div>
      </section>

      <Container className="py-22">
        <h2 className="hg-section-title mb-9">{t('about.values')}</h2>
        {values.map((v) => (
          <div key={v.title} className="flex flex-col gap-x-12 gap-y-2 border-t border-line py-7 md:flex-row">
            <h3 className="flex-1 text-[22px] leading-tight font-bold tracking-[-0.02em] text-accent-text">{v.title}</h3>
            <p className="flex-[1.6] text-lg">{v.desc}</p>
          </div>
        ))}
      </Container>

      {regions && coverage && (
        <section className="bg-bg-elevated text-accent-text">
          <Container className="py-18">
            <dl className="flex flex-col gap-10 md:flex-row md:gap-12">
              {[
                { value: regions.length, label: t('about.regions') },
                { value: coverage.places, label: t('about.places') },
                { value: coverage.languages, label: t('about.languages') },
              ].map((x) => (
                <div key={x.label} className="flex flex-1 flex-col-reverse justify-end gap-3">
                  <dt className="text-lg">{x.label}</dt>
                  <dd className="text-[clamp(72px,10vw,144px)] leading-[.95] font-bold tracking-[-0.06em]">
                    {x.value.toLocaleString()}
                  </dd>
                </div>
              ))}
            </dl>
          </Container>
        </section>
      )}
    </div>
  )
}

export default About
