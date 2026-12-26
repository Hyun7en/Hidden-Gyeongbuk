import { useTheme } from '../context/ThemeContext'

/**
 * 브랜드 로고(ADR-028). 색이 다른 세 벌 중 하나를 테마와 놓인 바탕으로 고른다.
 * 어두운 화면과 푸터(`deep`)는 바탕이 늘 어두워 같은 것을 쓴다.
 */
function Logo({ on = 'bg', height = 45 }: { on?: 'bg' | 'band' | 'deep'; height?: number }) {
  const { theme } = useTheme()
  const file =
    theme === 'dark' || on === 'deep' ? 'logo-on-dark.svg' : on === 'band' ? 'logo-on-band.svg' : 'logo-on-light.svg'
  return (
    <img src={`/assets/${file}`} alt="Hidden Gyeongbuk" height={height} style={{ display: 'block', height }} />
  )
}

export default Logo
