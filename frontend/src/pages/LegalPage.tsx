import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { Button } from '../components/Button'
import Container from '../components/Container'

interface Section {
  t: string
  b: string[]
}

/** 개정 이력 한 건. 개정이 생기면 i18n의 `versions` 배열에 쌓인다. */
interface Version {
  effective: string
  note: string
}

/**
 * S9 이용약관 / S10 개인정보처리방침. 두 화면은 구조가 같고 본문만 다르다(화면 설계서 S9·S10).
 *
 * <p><b>본문은 초안이다.</b> 서비스가 실제로 무엇을 수집하는지(회원가입 없음, GPS 미수집,
 * 쿠키 미사용, Kakao SDK가 브라우저에서 직접 통신)에 맞춰 작성했으나, 법적 효력을 주장하려면
 * 전문가 검토가 필요하다. 사람이 정해야 하는 자리는 본문에 【확인 필요: …】로 표시돼 있다.
 *
 * <p>개인정보처리방침은 개인정보보호법상 필수 기재사항이 있어 <b>검토 전 배포하면 안 된다</b>.
 */
function LegalPage({ kind }: { kind: 'terms' | 'privacy' }) {
  const { t } = useTranslation()
  const doc = kind === 'terms' ? 'legal.termsDoc' : 'legal.privacyDoc'
  const title = t(`${doc}.title`)
  // 키가 없으면 t()가 키 문자열을 돌려주므로 배열인지 확인하고 쓴다 — 아니면 .map에서 터진다.
  const rawSummary = t(`${doc}.summary`, { returnObjects: true })
  const rawSections = t(`${doc}.sections`, { returnObjects: true })
  const summary: string[] = Array.isArray(rawSummary) ? (rawSummary as string[]) : []
  const sections: Section[] = Array.isArray(rawSections) ? (rawSections as Section[]) : []

  const effectiveDate = t(`${doc}.effectiveDate`)
  const rawVersions = t(`${doc}.versions`, { returnObjects: true })
  const versions: Version[] = Array.isArray(rawVersions) ? (rawVersions as Version[]) : []
  const [historyOpen, setHistoryOpen] = useState(false)

  return (
    <div className="screen-in">
      <section className="hg-band">
        <Container className="pt-7 pb-14">
          <div className="flex flex-wrap items-end justify-between gap-6">
            <h1 className="hg-page-title">{title}</h1>
            <Button outline className="print:hidden" onClick={() => window.print()}>
              {t('legal.print')}
            </Button>
          </div>
          <p className="mt-5 flex flex-wrap items-center gap-x-4 font-medium">
            <span>
              {t('legal.effective')} {effectiveDate || t('legal.draft')}
            </span>
            {/*
              개정 이력은 표로 펼쳐두지 않는다 — 대부분의 이용자에겐 불필요한 정보라 본문 앞을
              막기만 한다. 필요한 사람만 열어 보게 하고, 보관 자체는 유지한다(화면 설계서 S9).
              개정 전에는 링크 자체를 띄우지 않는다.
            */}
            {versions.length > 0 && (
              <button
                type="button"
                aria-expanded={historyOpen}
                onClick={() => setHistoryOpen((v) => !v)}
                className="min-h-11 cursor-pointer underline underline-offset-4 print:hidden"
              >
                {historyOpen ? t('legal.close') : t('legal.prevVersion')}
              </button>
            )}
          </p>
          {!effectiveDate && <p className="mt-1">{t('legal.draftNotice')}</p>}

          {historyOpen && (
            <div className="mt-6">
              <h2 className="text-lg font-bold">{t('legal.history')}</h2>
              <ul className="mt-2 flex flex-col gap-2">
                {versions.map((v) => (
                  <li key={v.effective}>
                    {v.effective} — {v.note}
                  </li>
                ))}
              </ul>
            </div>
          )}

          {/* 친화적 요약 — 조항 전문 앞에 핵심만. 법적 효력은 아래 조항에 있다 */}
          <div className="mt-12 flex flex-col gap-x-18 gap-y-4 md:flex-row">
            <h2 className="flex-none text-[22px] leading-tight font-bold tracking-[-0.02em] md:w-[200px]">
              {t('legal.summary')}
            </h2>
            <div className="max-w-[720px] min-w-0 flex-1">
              <ul className="flex list-disc flex-col gap-2.5 pl-5 text-lg leading-[1.55]">
                {summary.map((s) => (
                  <li key={s}>{s}</li>
                ))}
              </ul>
              <p className="mt-7 text-[15px] leading-normal">{t('legal.summaryNote')}</p>
            </div>
          </div>
        </Container>
      </section>

      <Container className="flex flex-col gap-x-18 gap-y-10 pt-16 pb-24 md:flex-row md:items-start">
        <nav aria-label={t('legal.toc')} className="flex-none md:sticky md:top-6 md:w-[200px] print:hidden">
          <h2 className="mb-2 text-lg font-bold text-accent-text">{t('legal.toc')}</h2>
          <ul>
            {sections.map((s, i) => (
              <li key={s.t}>
                <a href={`#sec-${i}`} className="flex min-h-11 items-center py-2 text-[15px] leading-[1.4] text-text hover:underline hover:underline-offset-4">
                  {s.t}
                </a>
              </li>
            ))}
          </ul>
        </nav>

        {/* 접지 않고 전문 노출 — 약관은 찾아 읽는 문서라 펼침 조작을 요구하지 않는다 */}
        <article className="max-w-[720px] min-w-0 flex-1 text-[17px] leading-[1.65]">
          {sections.map((s, i) => (
            <section key={s.t} id={`sec-${i}`} className="scroll-mt-6 border-line pb-9 not-first:border-t not-first:pt-9">
              <h2 className="mb-3.5 text-[22px] leading-tight font-bold tracking-[-0.02em] text-accent-text">{s.t}</h2>
              {s.b.length > 1 ? (
                <ol className="flex list-decimal flex-col gap-2.5 pl-6">
                  {s.b.map((p) => (
                    <li key={p} className="pl-1.5">
                      {p}
                    </li>
                  ))}
                </ol>
              ) : (
                <p>{s.b[0]}</p>
              )}
            </section>
          ))}
          <p className="border-t border-line pt-6 text-[15px] text-text-soft">{t('legal.authoritative')}</p>
          {kind === 'terms' && (
            <Link to="/privacy" className="mt-6 inline-flex min-h-11 items-center underline underline-offset-4 print:hidden">
              {t('legal.privacyLink')}
            </Link>
          )}
        </article>
      </Container>
    </div>
  )
}

export default LegalPage
