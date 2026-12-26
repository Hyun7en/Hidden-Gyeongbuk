import { useTranslation } from 'react-i18next'
import { ButtonLink } from '../components/Button'
import RegionPhoto from '../components/RegionPhoto'
import { useRegions } from '../hooks/useRegions'

/** 없는 주소. 서버는 모르는 경로에도 index.html을 주므로(SpaForwardingConfig) 화면이 직접 알린다. */
function NotFound() {
  const { t } = useTranslation()
  const { regions } = useRegions()

  return (
    <div className="screen-in @container">
      <section className="hg-band flex flex-col lg:flex-row">
        <div className="hg-gutter-left flex min-w-0 flex-1 flex-col items-start justify-between gap-12 pt-7 pr-6 pb-18">
          <div>
            <h1 className="hg-page-title">{t('notFound.title')}</h1>
            <p className="mt-5 max-w-[420px] text-lg">{t('notFound.desc')}</p>
          </div>
          <div className="flex flex-wrap gap-2.5">
            <ButtonLink to="/">{t('notFound.home')}</ButtonLink>
            <ButtonLink to="/places" outline>
              {t('notFound.places')}
            </ButtonLink>
          </div>
        </div>
        <RegionPhoto regions={regions} className="hg-sleeve-left h-[clamp(320px,44vw,600px)] lg:flex-1" />
      </section>
    </div>
  )
}

export default NotFound
