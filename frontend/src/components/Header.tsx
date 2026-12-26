import { Link, matchPath, useLocation } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import Container from './Container'
import { ThemeIcon } from './Icons'
import Logo from './Logo'
import { useLanguage, type Lang } from '../context/LanguageContext'
import { useTheme } from '../context/ThemeContext'

// 새 언어를 추가하려면 여기에 항목만 더하면 된다 — 단 화면만 바뀔 뿐이라, 실제 콘텐츠가
// 그 언어로 나오려면 백엔드 작업이 먼저다: LanguageRegistry에 언어를 등록하고 수집·번역까지
// 끝나 있어야 한다. 등록되지 않은 값을 보내면 기준 언어(ko)로 떨어진다.
const LANGUAGES: { code: Lang; label: string }[] = [
  { code: 'ko', label: '한국어' },
  { code: 'en', label: 'English' },
]

// 색면(`band`)으로 시작하는 화면. 헤더도 같은 바탕을 깔아 색면과 이어지게 한다.
const BAND_SCREENS = ['/', '/regions/:regionId', '/places/:placeId', '/recommend', '/recommend/results/:rank?']

/**
 * 전 화면 공통 헤더 — 로고 + 언어 선택기 + 다크모드 토글.
 *
 * <b>뒤로가기 버튼은 어느 화면에도 없다</b>(ADR-022). PWA를 쓰지 않는 일반 반응형 웹이라
 * 브라우저 뒤로가기가 항상 존재하고, 로고가 이미 "홈으로"를 담당해 자체 버튼은 중복이다.
 * 그래서 브라우저 뒤로가기가 <b>유일한 복귀 경로</b>이며, 라우팅을 건드릴 때마다 확인해야 한다.
 */
function Header() {
  const { t } = useTranslation()
  const { lang, setLang } = useLanguage()
  const { theme, toggle } = useTheme()
  const { pathname } = useLocation()
  const onBand = BAND_SCREENS.some((path) => matchPath(path, pathname))

  return (
    <header className={`hg-header ${onBand ? 'hg-band' : ''}`}>
      <Container className="hg-bar">
        <Link to="/" className="hg-brand" aria-label="Hidden Gyeongbuk">
          <Logo on={onBand ? 'band' : 'bg'} />
        </Link>
        <div className="hg-actions">
          <select
            className="hg-lang"
            value={lang}
            aria-label="Language"
            onChange={(e) => setLang(e.target.value as Lang)}
          >
            {LANGUAGES.map((l) => (
              <option key={l.code} value={l.code}>
                {l.label}
              </option>
            ))}
          </select>
          <button
            type="button"
            className="hg-icon-btn"
            aria-label={theme === 'dark' ? t('common.a11yToLight') : t('common.a11yToDark')}
            aria-pressed={theme === 'dark'}
            onClick={toggle}
          >
            <ThemeIcon />
          </button>
        </div>
      </Container>
    </header>
  )
}

export default Header
