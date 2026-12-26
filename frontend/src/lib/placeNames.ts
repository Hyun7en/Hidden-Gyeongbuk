/** 견줄 때 띄어쓰기와 문장 부호는 보지 않는다. */
const plain = (text: string) => text.replace(/[^\p{L}\p{N}]/gu, '')

/**
 * 화면에 나란히 둘 이름과 한글 이름. 같은 이름이 두 번 보이지 않게 한다.
 *
 * 영문 이름은 "Buseoksa (부석사)"처럼 괄호에 한글을 단 것이 많다. 괄호 속이 한글 이름과 겹치면
 * 괄호를 뺀다. 영문이 없어 국문으로 대신 받은 이름은 한글 이름과 같으므로 하나만 남긴다.
 */
export function placeNames(title: string | null, titleLocal: string | null) {
  const name = title ?? ''
  if (!titleLocal || titleLocal === name) return { name, local: null }

  // 한글이 나오는 괄호부터 끝까지. 한글 이름 안에도 괄호가 있을 수 있어 짝을 세지 않고 통째로 본다.
  const [, bare, inner] = name.match(/^(.+?)\s*\(([^()]*\p{Script=Hangul}.*)\)\s*$/u) ?? []
  const a = plain(inner ?? '')
  const b = plain(titleLocal)
  const repeated = a !== '' && (a.includes(b) || b.includes(a))
  return { name: repeated ? bare : name, local: titleLocal }
}
