import { useEffect, useLayoutEffect, useRef } from 'react'
import { useLocation, useNavigationType } from 'react-router-dom'

/** 사용자가 직접 움직이려 하면 위치를 되돌리던 것을 멈춘다. */
const USER_INPUTS = ['wheel', 'touchstart', 'pointerdown', 'keydown'] as const

/**
 * 링크나 버튼으로 다른 화면에 가면 맨 위에서 시작하고, 뒤로가기와 앞으로가기는 보던 위치로 돌아간다.
 * 같은 화면에서 주소만 바뀌면(종류, 검색, 다른 코스 펼치기, 목차) 건드리지 않는다.
 *
 * 돌아온 위치를 브라우저에만 맡기지 않는 이유: 목록을 다시 받는 동안 화면이 짧아 중간에서 멈춘다.
 * react-router의 ScrollRestoration은 데이터 라우터에서만 쓸 수 있다.
 */
export function useScrollPosition() {
  const { key, pathname, hash } = useLocation()
  const type = useNavigationType()
  // 추천 결과는 펼친 코스가 주소에 있어도 한 화면이다.
  const screen = pathname.replace(/^(\/recommend\/results)\/.*/, '$1')
  // 처음 연 화면과 목차로 옮긴 자리는 key가 모두 'default'라 주소를 함께 쓴다.
  const entry = key + pathname + hash

  const shown = useRef({ screen, entry })
  const positions = useRef(new Map<string, number>())
  // 새 화면이 그려지면 브라우저가 위치를 줄일 수 있어, 떠나기 전의 값을 미리 적어 둔다.
  const lastY = useRef(0)
  const restoring = useRef<{ y: number; stop: () => void } | null>(null)

  useEffect(() => {
    const remember = () => {
      lastY.current = window.scrollY
    }
    window.addEventListener('scroll', remember, { passive: true })
    return () => window.removeEventListener('scroll', remember)
  }, [])

  useLayoutEffect(() => {
    const left = shown.current
    if (left.entry === entry) return
    shown.current = { screen, entry }
    // 되돌리는 중에 떠나면 화면이 짧아 중간에 멈춘 값일 수 있으니, 되돌리려던 위치를 적는다.
    positions.current.set(left.entry, restoring.current?.y ?? lastY.current)
    if (left.screen === screen) return

    restoring.current?.stop()
    if (type !== 'POP') {
      window.scrollTo(0, 0)
      return
    }
    const y = positions.current.get(entry)
    if (y === undefined) return
    const stop = restore(y, () => {
      restoring.current = null
    })
    restoring.current = { y, stop }
  }, [screen, entry, type])
}

/**
 * 화면의 길이가 바뀔 때마다 보던 위치로 다시 옮긴다. 한 번 닿아도 멈추지 않는다. 상세에서 다른 상세로
 * 돌아오면 앞 장소의 내용이 잠깐 남아 있어, 닿은 뒤에 화면이 비었다가 다시 채워진다.
 */
function restore(y: number, onStop: () => void): () => void {
  const move = () => window.scrollTo(0, y)
  const observer = new ResizeObserver(move)
  function stop() {
    observer.disconnect()
    for (const name of USER_INPUTS) window.removeEventListener(name, stop)
    onStop()
  }
  observer.observe(document.documentElement)
  for (const name of USER_INPUTS) window.addEventListener(name, stop, { passive: true })
  move()
  return stop
}
