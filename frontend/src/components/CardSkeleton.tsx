/**
 * 카드 로딩 자리표시자. {@link Card}와 같은 클래스로 만들어 크기가 카드를 따라간다 — 실제 데이터가
 * 도착해도 목록이 튀지 않고, 카드 치수를 바꿔도 여기를 따로 고칠 일이 없다.
 */
function CardSkeleton({ variant = 'place' }: { variant?: 'place' | 'region' }) {
  return (
    <div className={`hg-card hg-card-${variant}`} aria-hidden="true">
      <div className="hg-img hg-skeleton" />
      <div className="hg-body">
        <p className="hg-title">
          <span className="hg-skeleton inline-block w-[70%]">&nbsp;</span>
        </p>
        {variant === 'place' && (
          <p className="hg-meta">
            <span className="hg-skeleton w-[45%]">&nbsp;</span>
          </p>
        )}
      </div>
    </div>
  )
}

export default CardSkeleton
