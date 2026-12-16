export default function Pagination({ page, pageCount, onChange }) {
  if (pageCount <= 1) return null

  const pages = []
  const window = 2
  for (let i = 1; i <= pageCount; i++) {
    if (i === 1 || i === pageCount || (i >= page - window && i <= page + window)) {
      pages.push(i)
    } else if (pages[pages.length - 1] !== '…') {
      pages.push('…')
    }
  }

  return (
    <nav className="pagination" aria-label="Sayfalama">
      <button
        type="button"
        className="page-btn"
        disabled={page <= 1}
        onClick={() => onChange(page - 1)}
      >
        ‹
      </button>
      {pages.map((p, idx) => (
        p === '…' ? (
          <span key={`e-${idx}`} className="page-ellipsis">…</span>
        ) : (
          <button
            key={p}
            type="button"
            className={`page-btn ${page === p ? 'active' : ''}`}
            onClick={() => onChange(p)}
          >
            {p}
          </button>
        )
      ))}
      <button
        type="button"
        className="page-btn"
        disabled={page >= pageCount}
        onClick={() => onChange(page + 1)}
      >
        ›
      </button>
    </nav>
  )
}
