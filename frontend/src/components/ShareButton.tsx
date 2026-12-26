import { useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { shareToKakao } from '../lib/kakaoShare'
import { Button } from './Button'

// 공유 대상은 window.location.href다. CourseDetail도 URL에 추천 조건 쿼리가 실려 있어
// (FR-C-06) 받는 사람이 새 탭에서 열면 같은 조건으로 재계산해 동일 코스를 복원한다.

// 브랜드 아이콘 path는 simple-icons(단색 path, 24x24 viewBox)에서 그대로 가져옴.
// KakaoTalk만 예외 — 브랜드 옐로(#FEE500) 위의 흰 아이콘은 보이지 않아 어두운 색으로 얹는다.
const KAKAO_PATH =
  'M22.125 0H1.875C.8394 0 0 .8394 0 1.875v20.25C0 23.1606.8394 24 1.875 24h20.25C23.1606 24 24 23.1606 24 22.125V1.875C24 .8394 23.1606 0 22.125 0zM12 18.75c-.591 0-1.1697-.0413-1.7317-.1209-.5626.3965-3.813 2.6797-4.1198 2.7225 0 0-.1258.0489-.2328-.0141s-.0876-.2282-.0876-.2282c.0322-.2198.8426-3.0183.992-3.5333-2.7452-1.36-4.5701-3.7686-4.5701-6.5135C2.25 6.8168 6.6152 3.375 12 3.375s9.75 3.4418 9.75 7.6875c0 4.2457-4.3652 7.6875-9.75 7.6875zM8.0496 9.8672h-.8777v3.3417c0 .2963-.2523.5372-.5625.5372s-.5625-.2409-.5625-.5372V9.8672h-.8777c-.3044 0-.552-.2471-.552-.5508s.2477-.5508.552-.5508h2.8804c.3044 0 .552.2471.552.5508s-.2477.5508-.552.5508zm10.9879 2.9566a.558.558 0 0 1 .108.4167.5588.5588 0 0 1-.2183.371.5572.5572 0 0 1-.3383.1135.558.558 0 0 1-.4493-.2236l-1.3192-1.7479-.1952.1952v1.2273a.5635.5635 0 0 1-.5627.5628.563.563 0 0 1-.5625-.5625V9.3281c0-.3102.2523-.5625.5625-.5625s.5625.2523.5625.5625v1.209l1.5694-1.5694c.0807-.0807.1916-.1252.312-.1252.1404 0 .2814.0606.3871.1661.0985.0984.1573.2251.1654.3566.0082.1327-.036.2542-.1241.3425l-1.2818 1.2817 1.3845 1.8344zm-8.3502-3.5023c-.095-.2699-.3829-.5475-.7503-.5557-.3663.0083-.6542.2858-.749.5551l-1.3455 3.5415c-.1708.5305-.0217.7272.1333.7988a.8568.8568 0 0 0 .3576.0776c.2346 0 .4139-.0952.4678-.2481l.2787-.7297 1.7152.0001.2785.7292c.0541.1532.2335.2484.4681.2484a.8601.8601 0 0 0 .3576-.0775c.1551-.0713.3041-.2681.1329-.7999l-1.3449-3.5398zm-1.3116 2.4433l.5618-1.5961.5618 1.5961H9.3757zm5.9056 1.3836c0 .2843-.2418.5156-.5391.5156h-1.8047c-.2973 0-.5391-.2314-.5391-.5156V9.3281c0-.3102.2576-.5625.5742-.5625s.5742.2523.5742.5625v3.3047h1.1953c.2974 0 .5392.2314.5392.5156z'

const WHATSAPP_PATH =
  'M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 01-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 01-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 012.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0012.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 005.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 00-3.48-8.413Z'

const FACEBOOK_PATH =
  'M9.101 23.691v-7.98H6.627v-3.667h2.474v-1.58c0-4.085 1.848-5.978 5.858-5.978.401 0 .955.042 1.468.103a8.68 8.68 0 0 1 1.141.195v3.325a8.623 8.623 0 0 0-.653-.036 26.805 26.805 0 0 0-.733-.009c-.707 0-1.259.096-1.675.309a1.686 1.686 0 0 0-.679.622c-.258.42-.374.995-.374 1.752v1.297h3.919l-.386 2.103-.287 1.564h-3.246v8.245C19.396 23.238 24 18.179 24 12.044c0-6.627-5.373-12-12-12s-12 5.373-12 12c0 5.628 3.874 10.35 9.101 11.647Z'

const X_PATH =
  'M14.234 10.162 22.977 0h-2.072l-7.591 8.824L7.251 0H.258l9.168 13.343L.258 24H2.33l8.016-9.318L16.749 24h6.993zm-2.837 3.299-.929-1.329L3.076 1.56h3.182l5.965 8.532.929 1.329 7.754 11.09h-3.182z'

const INSTAGRAM_PATH =
  'M7.0301.084c-1.2768.0602-2.1487.264-2.911.5634-.7888.3075-1.4575.72-2.1228 1.3877-.6652.6677-1.075 1.3368-1.3802 2.127-.2954.7638-.4956 1.6365-.552 2.914-.0564 1.2775-.0689 1.6882-.0626 4.947.0062 3.2586.0206 3.6671.0825 4.9473.061 1.2765.264 2.1482.5635 2.9107.308.7889.72 1.4573 1.388 2.1228.6679.6655 1.3365 1.0743 2.1285 1.38.7632.295 1.6361.4961 2.9134.552 1.2773.056 1.6884.069 4.9462.0627 3.2578-.0062 3.668-.0207 4.9478-.0814 1.28-.0607 2.147-.2652 2.9098-.5633.7889-.3086 1.4578-.72 2.1228-1.3881.665-.6682 1.0745-1.3378 1.3795-2.1284.2957-.7632.4966-1.636.552-2.9124.056-1.2809.0692-1.6898.063-4.948-.0063-3.2583-.021-3.6668-.0817-4.9465-.0607-1.2797-.264-2.1487-.5633-2.9117-.3084-.7889-.72-1.4568-1.3876-2.1228C21.2982 1.33 20.628.9208 19.8378.6165 19.074.321 18.2017.1197 16.9244.0645 15.6471.0093 15.236-.005 11.977.0014 8.718.0076 8.31.0215 7.0301.0839m.1402 21.6932c-1.17-.0509-1.8053-.2453-2.2287-.408-.5606-.216-.96-.4771-1.3819-.895-.422-.4178-.6811-.8186-.9-1.378-.1644-.4234-.3624-1.058-.4171-2.228-.0595-1.2645-.072-1.6442-.079-4.848-.007-3.2037.0053-3.583.0607-4.848.05-1.169.2456-1.805.408-2.2282.216-.5613.4762-.96.895-1.3816.4188-.4217.8184-.6814 1.3783-.9003.423-.1651 1.0575-.3614 2.227-.4171 1.2655-.06 1.6447-.072 4.848-.079 3.2033-.007 3.5835.005 4.8495.0608 1.169.0508 1.8053.2445 2.228.408.5608.216.96.4754 1.3816.895.4217.4194.6816.8176.9005 1.3787.1653.4217.3617 1.056.4169 2.2263.0602 1.2655.0739 1.645.0796 4.848.0058 3.203-.0055 3.5834-.061 4.848-.051 1.17-.245 1.8055-.408 2.2294-.216.5604-.4763.96-.8954 1.3814-.419.4215-.8181.6811-1.3783.9-.4224.1649-1.0577.3617-2.2262.4174-1.2656.0595-1.6448.072-4.8493.079-3.2045.007-3.5825-.006-4.848-.0608M16.953 5.5864A1.44 1.44 0 1 0 18.39 4.144a1.44 1.44 0 0 0-1.437 1.4424M5.8385 12.012c.0067 3.4032 2.7706 6.1557 6.173 6.1493 3.4026-.0065 6.157-2.7701 6.1506-6.1733-.0065-3.4032-2.771-6.1565-6.174-6.1498-3.403.0067-6.156 2.771-6.1496 6.1738M8 12.0077a4 4 0 1 1 4.008 3.9921A3.9996 3.9996 0 0 1 8 12.0077'

const INSTAGRAM_GRADIENT =
  'radial-gradient(circle at 30% 107%, #fdf497 0%, #fdf497 5%, #fd5949 45%, #d6249f 60%, #285aeb 90%)'

function BrandIcon({ path, fill }: { path: string; fill: string }) {
  return (
    <svg viewBox="0 0 24 24" className="h-5 w-5" fill={fill} aria-hidden="true">
      <path d={path} />
    </svg>
  )
}

function CopyIcon() {
  return (
    <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="1.7" aria-hidden="true">
      <rect x="8" y="8" width="12" height="12" />
      <path d="M16 8V4H4v12h4" />
    </svg>
  )
}

function IconCircle({ background, children }: { background?: string; children: ReactNode }) {
  return (
    <span
      className={`flex h-11 w-11 flex-none items-center justify-center rounded-full ${background ? '' : 'border-[1.5px] border-accent-text text-accent-text'}`}
      style={{ background }}
    >
      {children}
    </span>
  )
}

type ShareContext = {
  title: string
  description?: string
  imageUrl?: string
}

function ShareButton({ title, description, imageUrl, className }: ShareContext & { className?: string }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const wrapperRef = useRef<HTMLDivElement>(null)
  const buttonRef = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    if (!open && !notice) return
    function onPointerDown(e: MouseEvent) {
      if (wrapperRef.current && !wrapperRef.current.contains(e.target as Node)) {
        setOpen(false)
        setNotice(null)
      }
    }
    function onKeyDown(e: KeyboardEvent) {
      if (e.key === 'Escape') close()
    }
    document.addEventListener('mousedown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('mousedown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [open, notice])

  // 창이 닫히면 안에 있던 초점이 갈 곳을 잃는다 — 열었던 버튼으로 돌려보낸다.
  function close() {
    setOpen(false)
    setNotice(null)
    buttonRef.current?.focus()
  }

  function flashNotice(message: string) {
    setNotice(message)
    setTimeout(() => setNotice((current) => (current === message ? null : current)), 2500)
  }

  async function copyLink(done: string) {
    try {
      await navigator.clipboard.writeText(window.location.href)
      flashNotice(done)
    } catch {
      // 직접 복사할 동안 두고, 바깥을 누르거나 공유를 다시 열면 지운다.
      setNotice(t('common.copyLinkFailed'))
    }
  }

  async function handleKakao() {
    close()
    try {
      await shareToKakao({ title, description, imageUrl, url: window.location.href })
    } catch {
      flashNotice(t('common.shareKakaoFailed'))
    }
  }

  function handleWhatsapp() {
    close()
    const text = `${title} ${window.location.href}`
    window.open(`https://wa.me/?text=${encodeURIComponent(text)}`, '_blank', 'noopener,noreferrer')
  }

  function handleFacebook() {
    close()
    const url = `https://www.facebook.com/sharer/sharer.php?u=${encodeURIComponent(window.location.href)}`
    window.open(url, '_blank', 'noopener,noreferrer')
  }

  function handleX() {
    close()
    const url = `https://twitter.com/intent/tweet?url=${encodeURIComponent(window.location.href)}&text=${encodeURIComponent(title)}`
    window.open(url, '_blank', 'noopener,noreferrer')
  }

  async function handleInstagram() {
    close()
    await copyLink(t('common.shareInstagramHint'))
  }

  async function handleCopyLink() {
    close()
    await copyLink(t('common.copied'))
  }

  const channels: { key: string; label: string; onClick: () => void; icon: ReactNode }[] = [
    {
      key: 'kakao',
      label: t('common.shareKakao'),
      onClick: handleKakao,
      icon: (
        <IconCircle background="#FEE500">
          <BrandIcon path={KAKAO_PATH} fill="#191600" />
        </IconCircle>
      ),
    },
    {
      key: 'whatsapp',
      label: t('common.shareWhatsapp'),
      onClick: handleWhatsapp,
      icon: (
        <IconCircle background="#25D366">
          <BrandIcon path={WHATSAPP_PATH} fill="#fff" />
        </IconCircle>
      ),
    },
    {
      key: 'facebook',
      label: t('common.shareFacebook'),
      onClick: handleFacebook,
      icon: (
        <IconCircle background="#1877F2">
          <BrandIcon path={FACEBOOK_PATH} fill="#fff" />
        </IconCircle>
      ),
    },
    {
      key: 'x',
      label: t('common.shareX'),
      onClick: handleX,
      icon: (
        <IconCircle background="#000000">
          <BrandIcon path={X_PATH} fill="#fff" />
        </IconCircle>
      ),
    },
    {
      key: 'instagram',
      label: t('common.shareInstagram'),
      onClick: handleInstagram,
      icon: (
        <IconCircle background={INSTAGRAM_GRADIENT}>
          <BrandIcon path={INSTAGRAM_PATH} fill="#fff" />
        </IconCircle>
      ),
    },
    {
      key: 'copy',
      label: t('common.copyLink'),
      onClick: handleCopyLink,
      icon: (
        <IconCircle>
          <CopyIcon />
        </IconCircle>
      ),
    },
  ]

  return (
    <div ref={wrapperRef} className={className ?? 'absolute right-3 top-3 z-20 rounded-pill bg-bg'}>
      <Button
        ref={buttonRef}
        outline
        expanded={open}
        onClick={() => {
          setNotice(null)
          setOpen((v) => !v)
        }}
      >
        {t('common.share')}
      </Button>

      {open ? (
        <div
          role="group"
          aria-label={t('common.share')}
          className="absolute right-0 top-full z-20 mt-3 grid w-[min(420px,calc(100vw-60px))] grid-cols-[repeat(auto-fit,minmax(140px,1fr))] gap-1 border-[1.5px] border-accent-text bg-bg p-3"
        >
          {channels.map((ch) => (
            <button
              key={ch.key}
              type="button"
              onClick={ch.onClick}
              className="flex min-h-[60px] cursor-pointer items-center gap-3 px-2 text-left text-base font-medium hover:bg-bg-elevated"
            >
              {ch.icon}
              {ch.label}
            </button>
          ))}
        </div>
      ) : null}

      {notice ? (
        <div
          role="status"
          className="absolute right-0 top-full z-20 mt-3 w-max max-w-[min(320px,calc(100vw-60px))] border-[1.5px] border-accent-text bg-bg px-4 py-3 text-base"
        >
          {notice}
        </div>
      ) : null}
    </div>
  )
}

export default ShareButton
