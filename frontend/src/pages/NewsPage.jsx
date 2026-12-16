import { useEffect, useMemo, useState } from 'react'
import { api } from '../services/api'
import Pagination from '../components/Pagination'

const PAGE_SIZE = 10

export default function NewsPage() {
  const [news, setNews] = useState([])
  const [delistOnly, setDelistOnly] = useState(false)
  const [page, setPage] = useState(1)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [refreshing, setRefreshing] = useState(false)
  const [deleting, setDeleting] = useState(false)

  const load = (only = delistOnly) => {
    setLoading(true)
    setError('')
    api.getNews(only)
      .then((data) => {
        const sorted = [...data].sort((a, b) => {
          const ta = a.publishedAt ? new Date(a.publishedAt).getTime() : 0
          const tb = b.publishedAt ? new Date(b.publishedAt).getTime() : 0
          return tb - ta
        })
        setNews(sorted)
        setPage(1)
      })
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false))
  }

  useEffect(() => { load(delistOnly) }, [delistOnly])

  const pageCount = Math.max(1, Math.ceil(news.length / PAGE_SIZE))
  const paged = useMemo(() => {
    const start = (page - 1) * PAGE_SIZE
    return news.slice(start, start + PAGE_SIZE)
  }, [news, page])

  useEffect(() => {
    if (page > pageCount) setPage(pageCount)
  }, [page, pageCount])

  const refresh = async () => {
    setRefreshing(true)
    try {
      await api.refreshNews()
      await load(delistOnly)
    } catch (e) {
      setError(e.message)
    } finally {
      setRefreshing(false)
    }
  }

  const removeOne = async (id) => {
    setError('')
    try {
      await api.deleteNews(id)
      setNews((prev) => prev.filter((x) => x.id !== id))
    } catch (e) {
      setError(e.message)
    }
  }

  const removeAll = async () => {
    if (!news.length) return
    if (!window.confirm('Tüm haberler silinsin mi?')) return
    setDeleting(true)
    setError('')
    try {
      await api.deleteAllNews()
      setNews([])
      setPage(1)
    } catch (e) {
      setError(e.message)
    } finally {
      setDeleting(false)
    }
  }

  return (
    <section className="page">
      <div className="page-head">
        <div>
          <h1>Haberler</h1>
          <p>Güncelden geçmişe · sayfalama · silme</p>
        </div>
        <div className="actions">
          <label className="toggle">
            <input
              type="checkbox"
              checked={delistOnly}
              onChange={(e) => setDelistOnly(e.target.checked)}
            />
            Sadece delist
          </label>
          {(news.length > 0 || deleting) && (
            <button
              className={`btn btn-ghost danger ${deleting ? 'is-busy' : ''}`}
              onClick={removeAll}
              disabled={deleting}
            >
              {deleting ? 'Siliniyor…' : 'Tümünü sil'}
            </button>
          )}
          <button className={`btn ${refreshing ? 'is-busy' : ''}`} onClick={refresh} disabled={refreshing}>
            {refreshing ? 'Yenileniyor…' : 'Yenile'}
          </button>
        </div>
      </div>

      {loading && <div className="state">Haberler yükleniyor…</div>}
      {error && <div className="state error">{error}</div>}
      {!loading && news.length > 0 && (
        <div className="page-meta">Toplam {news.length} haber · Sayfa {page}/{pageCount}</div>
      )}

      <div className="news-list">
        {paged.map((item) => (
          <article key={item.id} className={`news-item ${item.delistRelated ? 'delist' : ''}`}>
            <time className="card-date-corner" dateTime={item.publishedAt}>
              {formatDate(item.publishedAt)}
            </time>
            <button
              type="button"
              className="card-delete"
              title="Haberi sil"
              onClick={() => removeOne(item.id)}
            >
              ×
            </button>
            <div className="news-meta">
              <span>{item.source || 'Kaynak'}</span>
              {item.delistRelated && <span className="tag danger">DELIST</span>}
            </div>
            <h2>{item.title}</h2>
            {item.summaryTr && (
              <p className="summary-tr"><strong>Türkçe özet:</strong> {item.summaryTr}</p>
            )}
            {item.body && !item.summaryTr && <p>{truncate(item.body, 280)}</p>}
            {item.url && (
              <a href={item.url} target="_blank" rel="noreferrer">Haberi aç →</a>
            )}
          </article>
        ))}
        {!loading && !news.length && <div className="state">Henüz haber yok. Yenile’ye bas.</div>}
      </div>

      <Pagination page={page} pageCount={pageCount} onChange={setPage} />
    </section>
  )
}

function truncate(s, n) {
  if (!s) return ''
  return s.length > n ? `${s.slice(0, n)}…` : s
}

function formatDate(iso) {
  if (!iso) return 'Tarih yok'
  return new Date(iso).toLocaleString('tr-TR', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}
