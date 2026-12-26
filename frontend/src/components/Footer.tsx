import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import Container from './Container'
import Logo from './Logo'

/** 전 화면 공통 푸터. 밝은 화면과 어두운 화면 모두 `deep` 바탕이다. */
function Footer() {
  const { t } = useTranslation()
  const links = [
    { to: '/about', label: t('nav.about') },
    { to: '/contact', label: t('nav.contact') },
    { to: '/terms', label: t('nav.terms') },
    { to: '/privacy', label: t('nav.privacy') },
  ]

  return (
    <footer className="hg-footer mt-auto">
      <Container className="hg-bar">
        <Logo on="deep" />
        <nav>
          {links.map((l) => (
            <Link key={l.to} to={l.to}>
              {l.label}
            </Link>
          ))}
        </nav>
        <span>© 2026 Hidden Gyeongbuk</span>
        <p>
          {t('footer.photos')}{' '}
          <a href="https://api.visitkorea.or.kr/" target="_blank" rel="noopener noreferrer">
            TourAPI
          </a>{' '}
          (
          <a href="https://www.kogl.or.kr/info/license.do" target="_blank" rel="noopener noreferrer">
            {t('footer.license')}
          </a>
          )
        </p>
      </Container>
    </footer>
  )
}

export default Footer
