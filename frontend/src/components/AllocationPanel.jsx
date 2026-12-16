/** Temkinli alım/satım boyutu + teyit eşikleri — net, ayrı kutular. */
export default function AllocationPanel({
  buyPct,
  sellPct,
  hint,
  confirmThreshold,
  cancelThreshold,
}) {
  const hasAlloc = buyPct != null || sellPct != null || !!hint
  const hasThresh = !!confirmThreshold || !!cancelThreshold
  if (!hasAlloc && !hasThresh) return null

  const buy = buyPct ?? 0
  const sell = sellPct ?? 0

  return (
    <div className="alloc-panel">
      {hasAlloc && (
        <section className="alloc-section">
          <h3>Boyut önerisi</h3>
          <div className="alloc-pct-grid">
            <div className={`alloc-pct-card buy ${buy > 0 ? 'active' : 'muted'}`}>
              <span className="alloc-pct-label">Bu coini al</span>
              <span className="alloc-pct-value">%{buy}</span>
              <span className="alloc-pct-sub">portföy payı</span>
            </div>
            <div className={`alloc-pct-card sell ${sell > 0 ? 'active' : 'muted'}`}>
              <span className="alloc-pct-label">Bu coini sat / küçült</span>
              <span className="alloc-pct-value">%{sell}</span>
              <span className="alloc-pct-sub">mevcut pozisyon</span>
            </div>
          </div>
          {hint && <p className="alloc-hint-text">{hint}</p>}
          <p className="alloc-disclaimer">Temkinli risk boyutu — yatırım tavsiyesi değildir.</p>
        </section>
      )}

      {hasThresh && (
        <section className="thresh-section">
          <h3>Teyit eşikleri</h3>
          <div className="thresh-grid">
            {confirmThreshold && (
              <div className="thresh-card pos">
                <span className="thresh-badge">Pozitif teyit</span>
                <p>{confirmThreshold}</p>
              </div>
            )}
            {cancelThreshold && (
              <div className="thresh-card neg">
                <span className="thresh-badge">Negatif iptal</span>
                <p>{cancelThreshold}</p>
              </div>
            )}
          </div>
        </section>
      )}
    </div>
  )
}
