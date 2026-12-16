import { useEffect, useMemo, useState } from 'react'
import { api } from '../services/api'
import CandleChart from '../components/CandleChart'
import AllocationPanel from '../components/AllocationPanel'
import Pagination from '../components/Pagination'
import { fmtNum, fmtPct, fmtPrice } from '../utils/format'
import { parseDetailBlocks } from '../utils/signalDetail'

const PAGE_SIZE = 10

export default function NotificationsPage({ onRead }) {
  const [items, setItems] = useState([])
  const [side, setSide] = useState('')
  const [page, setPage] = useState(1)
  const [selected, setSelected] = useState(null)
  const [loading, setLoading] = useState(true)
  const [scanning, setScanning] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [error, setError] = useState('')

  const load = (filter = side) => {
    setLoading(true)
    api.getNotifications(filter || undefined)
      .then((data) => {
        const sorted = [...data].sort((a, b) => {
          const ta = new Date(a.relatedNewsPublishedAt || a.createdAt || 0).getTime()
          const tb = new Date(b.relatedNewsPublishedAt || b.createdAt || 0).getTime()
          return tb - ta
        })
        setItems(sorted)
        setPage(1)
        setSelected((prev) => {
          if (!sorted.length) return null
          if (prev && sorted.some((x) => x.id === prev.id)) {
            return sorted.find((x) => x.id === prev.id) || sorted[0]
          }
          return sorted[0]
        })
      })
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false))
  }

  useEffect(() => { load(side) }, [side])

  const pageCount = Math.max(1, Math.ceil(items.length / PAGE_SIZE))
  const paged = useMemo(() => {
    const start = (page - 1) * PAGE_SIZE
    return items.slice(start, start + PAGE_SIZE)
  }, [items, page])

  useEffect(() => {
    if (page > pageCount) setPage(pageCount)
  }, [page, pageCount])

  const open = async (item) => {
    setSelected(item)
    if (!item.read) {
      try {
        await api.markRead(item.id)
        setItems((prev) => prev.map((x) => x.id === item.id ? { ...x, read: true } : x))
        onRead?.()
      } catch { /* ignore */ }
    }
  }

  const scan = async () => {
    setScanning(true)
    setError('')
    try {
      await api.scanSignals()
      await load(side)
      onRead?.()
    } catch (e) {
      setError(e.message)
    } finally {
      setScanning(false)
    }
  }

  const removeOne = async (id, e) => {
    e?.stopPropagation?.()
    setError('')
    try {
      await api.deleteNotification(id)
      setItems((prev) => {
        const next = prev.filter((x) => x.id !== id)
        setSelected((cur) => (cur?.id === id ? (next[0] || null) : cur))
        return next
      })
      onRead?.()
    } catch (err) {
      setError(err.message)
    }
  }

  const removeAll = async () => {
    if (!items.length) return
    if (!window.confirm('Tüm bildirimler silinsin mi?')) return
    setDeleting(true)
    setError('')
    try {
      await api.deleteAllNotifications()
      setItems([])
      setSelected(null)
      setPage(1)
      onRead?.()
    } catch (err) {
      setError(err.message)
    } finally {
      setDeleting(false)
    }
  }

  return (
    <section className="page">
      <div className="page-head">
        <div>
          <h1>Bildirimler</h1>
          <p>Alım / satım fırsatları · sayfalama · silme</p>
        </div>
        <div className="actions">
          <select value={side} onChange={(e) => setSide(e.target.value)}>
            <option value="">Tümü</option>
            <option value="BUY">Alım</option>
            <option value="SELL">Satım</option>
            <option value="WATCH">İzle</option>
          </select>
          {(items.length > 0 || deleting) && (
            <button
              className={`btn btn-ghost danger ${deleting ? 'is-busy' : ''}`}
              onClick={removeAll}
              disabled={deleting}
            >
              {deleting ? 'Siliniyor…' : 'Tümünü sil'}
            </button>
          )}
          <button className={`btn ${scanning ? 'is-busy' : ''}`} onClick={scan} disabled={scanning}>
            {scanning ? 'Taranıyor…' : 'Şimdi tara'}
          </button>
        </div>
      </div>

      {error && <div className="state error">{error}</div>}
      {!loading && items.length > 0 && (
        <div className="page-meta">Toplam {items.length} bildirim · Sayfa {page}/{pageCount}</div>
      )}

      <div className="split">
        <div className="signal-list">
          {loading && <div className="state">Yükleniyor…</div>}
          {!loading && !items.length && (
            <div className="state">Henüz sinyal yok. “Şimdi tara” ile başlat.</div>
          )}
          {paged.map((item) => (
            <div
              key={item.id}
              className={`signal-card ${selected?.id === item.id ? 'active' : ''} ${item.side.toLowerCase()} ${item.read ? '' : 'unread'}`}
              onClick={() => open(item)}
              role="button"
              tabIndex={0}
              onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') open(item) }}
            >
              <time className="card-date-corner">
                {formatDate(item.relatedNewsPublishedAt || item.createdAt)}
              </time>
              <button
                type="button"
                className="card-delete"
                title="Bildirimi sil"
                onClick={(e) => removeOne(item.id, e)}
              >
                ×
              </button>
              <div className="signal-top">
                <strong>{item.symbol}</strong>
                <span className={`pill ${item.side.toLowerCase()}`}>
                  {item.side === 'BUY' ? 'AL' : item.side === 'WATCH' ? 'İZLE' : 'SAT'}
                </span>
              </div>
              <div className="signal-type">{signalTypeLabel(item.signalType, item.side)}</div>
              <p>{item.summaryTr || item.reason}</p>
            </div>
          ))}
          <Pagination page={page} pageCount={pageCount} onChange={setPage} />
        </div>

        <div className="signal-detail">
          {!selected && <div className="state">Detay için bir bildirim seç</div>}
          {selected && (
            <>
              <div className="detail-head">
                <h2>{selected.symbol}</h2>
                <span className={`pill ${selected.side.toLowerCase()}`}>
                  {notificationTitle(
                    selected.side,
                    selected.signalType,
                    selected.reason || selected.summaryTr,
                    selected.changePercent24h,
                  )}
                </span>
                <button
                  type="button"
                  className="btn btn-ghost danger"
                  onClick={() => removeOne(selected.id)}
                >
                  Bu bildirimi sil
                </button>
              </div>

              <div className="metrics">
                {selected.priceAtSignal != null && (
                  <div><label>Fiyat</label><strong>{fmtPrice(selected.priceAtSignal, 'TRY')}</strong></div>
                )}
                {selected.changePercent24h != null && (
                  <div>
                    <label>24s</label>
                    <strong className={selected.changePercent24h >= 0 ? 'up' : 'down'}>
                      {fmtPct(selected.changePercent24h)}
                    </strong>
                  </div>
                )}
                {selected.rsi != null && (
                  <div><label>RSI</label><strong>{fmtNum(selected.rsi)}</strong></div>
                )}
                {selected.smaFast != null && (
                  <div><label>SMA9</label><strong>{fmtPrice(selected.smaFast, 'TRY')}</strong></div>
                )}
                {selected.smaSlow != null && (
                  <div><label>SMA21</label><strong>{fmtPrice(selected.smaSlow, 'TRY')}</strong></div>
                )}
              </div>

              <h3>Türkçe özet</h3>
              <p className="summary-tr summary-tr-full">{selected.summaryTr || selected.reason}</p>

              {(() => {
                const parsed = parseDetailBlocks(selected.analysisDetail)
                return (
                  <>
                    <AllocationPanel
                      buyPct={selected.suggestBuyPct ?? parsed.buyPct}
                      sellPct={selected.suggestSellPct ?? parsed.sellPct}
                      hint={selected.allocationHint || parsed.allocHint}
                      confirmThreshold={parsed.confirm}
                      cancelThreshold={parsed.cancel}
                    />
                    {parsed.attention.length > 0 && (
                      <>
                        <h3>Dikkat Edilmesi Gerekenler</h3>
                        <ul className="signal-chips attention-list">
                          {parsed.attention.map((line) => (
                            <li key={line}>{line}</li>
                          ))}
                        </ul>
                      </>
                    )}
                  </>
                )
              })()}

              {selected.relatedNewsTitle && (
                <div className="related-news">
                  {selected.relatedNewsPublishedAt && (
                    <time className="card-date-corner">
                      {formatDate(selected.relatedNewsPublishedAt)}
                    </time>
                  )}
                  <h3>İlgili haber</h3>
                  <p>{selected.relatedNewsTitle}</p>
                  {selected.relatedNewsUrl && (
                    <a href={selected.relatedNewsUrl} target="_blank" rel="noreferrer">Haberi aç →</a>
                  )}
                </div>
              )}
              <p className="reason-text muted">Not: Yatırım tavsiyesi değildir.</p>

              <h3>Sinyal anındaki grafik</h3>
              {selected.chartSnapshot?.length ? (
                <CandleChart candles={selected.chartSnapshot} height={320} />
              ) : (
                <div className="state">Grafik anlık görüntüsü yok</div>
              )}
            </>
          )}
        </div>
      </div>
    </section>
  )
}

function signalTypeLabel(type, side) {
  if (!type) return side || ''
  if (/^NEWS_DELIST$/i.test(type)) return 'HABER / DELİST'
  if (/^NEWS_/i.test(type)) return 'HABER / HAREKET İZLEME'
  if (/^CRASH_RISK$/i.test(type)) return 'DÜŞÜŞ / YÜKSEK RİSK'
  if (/^BUY_WATCH$/i.test(type)) return 'ALIM İZLEME'
  if (/^STRONG_BUY|^BULLISH_CROSS/i.test(type)) return 'ALIM FIRSATI'
  return type
}

function notificationTitle(side, signalType, reason = '', changePct) {
  const r = `${reason || ''} ${signalType || ''}`
  if (/^NEWS_DELIST$/i.test(signalType || '')) return 'HABER / DELİST RİSKİ'
  if (/^NEWS_/i.test(signalType || '') || /haber\s*\/\s*(hareket\s*)?izleme/i.test(r)) return 'HABER / HAREKET İZLEME'
  if (/^CRASH_RISK$/i.test(signalType || '') || /düşüş|çöküş|yüksek risk/i.test(r)) return 'DÜŞÜŞ / YÜKSEK RİSK'
  if (/^BUY_WATCH$/i.test(signalType || '') || /alım izleme|geç giriş/i.test(r)) return 'ALIM İZLEME'
  // Aşırı şişmiş 24s → asla ALIM FIRSATI etiketi
  if (side === 'BUY' && changePct != null && changePct > 4.5) return 'ALIM İZLEME'
  if (side === 'BUY') return 'ALIM FIRSATI'
  if (side === 'WATCH') {
    if (/tepki|ortalama test/i.test(r)) return 'TEPKİ / İZLEME'
    if (/ivme kaybı/i.test(r)) return 'İZLE / İVME KAYBI'
    return 'İZLE / TEMKİN'
  }
  return 'SATIM / RİSK'
}

function formatDate(iso) {
  if (!iso) return '—'
  return new Date(iso).toLocaleString('tr-TR', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}
