import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '../components/Button'
import Container from '../components/Container'
import { DetailsIcon } from '../components/Icons'
import Tag from '../components/Tag'

const EMAIL = import.meta.env.VITE_CONTACT_EMAIL ?? 'hidden.gyeongbuk@gmail.com'

/**
 * S8 문의. 폼 없이 mailto 링크로만 구성한다 — 솔로 개발 구조에서 폼·수신 서버를 두는 것은
 * 과잉이라고 판단했다(화면 설계서 S8).
 *
 * 메일 앱이 없는 기기에서는 mailto가 아무 반응이 없으므로 <b>주소 복사 버튼을 함께 둔다</b>.
 */
function Contact() {
  const { t } = useTranslation()
  const types = [
    { key: 'bug', label: t('contact.bug') },
    { key: 'translation', label: t('contact.translation') },
    { key: 'partnership', label: t('contact.partnership') },
    { key: 'etc', label: t('contact.etc') },
  ]
  const [selected, setSelected] = useState(types[0].key)
  const [copyResult, setCopyResult] = useState<'copied' | 'copyFailed' | null>(null)

  const subject = types.find((x) => x.key === selected)?.label ?? ''
  const mailto = `mailto:${EMAIL}?subject=${encodeURIComponent(`[Hidden Gyeongbuk] ${subject}`)}`

  async function copyEmail() {
    try {
      await navigator.clipboard.writeText(EMAIL)
      setCopyResult('copied')
      setTimeout(() => setCopyResult((result) => (result === 'copied' ? null : result)), 2000)
    } catch {
      // 직접 복사할 동안 안내를 지우지 않는다.
      setCopyResult('copyFailed')
    }
  }

  return (
    <div className="screen-in">
      <section className="hg-band">
        <Container className="flex flex-col gap-x-18 gap-y-11 pt-7 pb-18 lg:flex-row">
          <div className="min-w-0 flex-1">
            <h1 className="hg-page-title">{t('contact.title')}</h1>
            <p className="mt-5 max-w-[440px] text-lg leading-normal">{t('contact.sub')}</p>
          </div>

          <div className="min-w-0 flex-1">
            <h2 className="mb-4 text-lg font-bold">{t('contact.type')}</h2>
            <div className="flex flex-wrap gap-2.5">
              {types.map((x) => (
                <Tag key={x.key} active={selected === x.key} onClick={() => setSelected(x.key)}>
                  {x.label}
                </Tag>
              ))}
            </div>

            <p className="mt-11 mb-6 text-[clamp(20px,2.3vw,30px)] font-bold tracking-[-0.03em] wrap-anywhere">{EMAIL}</p>
            <div className="flex flex-wrap gap-2.5">
              <a href={mailto} className="hg-cta hg-btn-desktop">
                {t('contact.send')}
              </a>
              <Button outline onClick={copyEmail}>
                {t('contact.copy')}
              </Button>
            </div>
            {/* 한 줄은 아래 여백에 들어가 화면이 밀리지 않는다 */}
            {copyResult && (
              <p role="status" className="-mb-[calc(1lh+8px)] pt-2">
                {t(`contact.${copyResult}`)}
              </p>
            )}
          </div>
        </Container>
      </section>

      {/* FAQ — 문의 상당수를 여기서 자체 해결해 응답 부담을 줄인다(화면 설계서 S8).
          여러 개를 동시에 열 수 있다 — 서로 비교하며 읽는 편이 자연스럽다. */}
      <Container className="flex flex-col gap-x-18 gap-y-8 pt-20 pb-26 lg:flex-row lg:items-start">
        <h2 className="hg-section-title flex-1">{t('contact.faq')}</h2>
        <div className="min-w-0 flex-2 border-b border-line">
          {[1, 2, 3, 4].map((i) => (
            <details key={i} open={i === 1} className="group border-t border-line">
              <summary className="flex min-h-17 cursor-pointer list-none items-center justify-between gap-5 py-3 text-xl font-semibold tracking-[-0.01em] hover:text-accent-text [&::-webkit-details-marker]:hidden">
                {t(`contact.q${i}`)}
                <DetailsIcon />
              </summary>
              <p className="max-w-[640px] pb-7 text-[17px]">{t(`contact.a${i}`)}</p>
            </details>
          ))}
        </div>
      </Container>
    </div>
  )
}

export default Contact
