import { useEffect, useMemo, useState } from 'react'
import { api } from '../services/api'
import CandleChart from '../components/CandleChart'
import { useFavorites } from '../hooks/useFavorites'
import { fmtNum, fmtPrice, intervalLabel } from '../utils/format'

const INTERVALS = ['1m', '5m', '15m', '1h', '4h', '1d']

export default function MarketsPage() {
  const [pairs, setPairs] = useState([])
  const [quote, setQuote] = useState('TRY')
  const [sort, setSort] = useState('change')
  const [q, setQ] = useState('')
  const [onlyFavorites, setOnlyFavorites] = useState(false)
  const [selected, setSelected] = useState(null)
  const [candles, setCandles] = useState([])
  const [interval, setInterval_] = useState('4h')
  const [loading, setLoading] = useState(true)
  const [chartLoading, setChartLoading] = useState(false)
  const [error, setError] = useState('')
  const [livePrice, setLivePrice] = useState(null)
  const [analysis, setAnalysis] = useState(null)
  const [analysisLoading, setAnalysisLoading] = useState(false)
  const [showAnalysis, setShowAnalysis] = useState(false)
  const { isFavorite, toggleFavorite } = useFavorites()

  const loadMarkets = () => {
    setLoading(true)
    api.getMarkets(quote, sort)
      .then((data) => {
        setPairs(data)
        if (!selected && data.length) setSelected(data[0])
        if (selected) {
          const fresh = data.find((p) => p.symbol === selected.symbol)
          if (fresh) {
            setSelected(fresh)
            setLivePrice(fresh.lastPrice)
          }
        }
      })
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false))
  }

  useEffect(() => { loadMarkets() }, [quote, sort])

  useEffect(() => {
    const id = setInterval(loadMarkets, 30000)
    return () => clearInterval(id)
  }, [quote, sort, selected?.symbol])

  useEffect(() => {
    if (!selected) return
    setChartLoading(true)
    setAnalysis(null)
    setShowAnalysis(false)
    api.getCandles(selected.symbol, interval, 250)
      .then((data) => {
        setCandles(data)
        if (data.length) setLivePrice(data[data.length - 1].close)
      })
      .catch((e) => setError(e.message))
      .finally(() => setChartLoading(false))
  }, [selected?.symbol, interval])

  useEffect(() => {
    if (!selected) return
    const id = setInterval(() => {
      api.getCandles(selected.symbol, interval, 250)
        .then((data) => {
          setCandles(data)
          if (data.length) setLivePrice(data[data.length - 1].close)
        })
        .catch(() => {})
      api.getPair(selected.symbol)
        .then((p) => {
          setSelected((prev) => prev && prev.symbol === p.symbol ? { ...prev, ...p } : prev)
          setLivePrice(p.lastPrice)
        })
        .catch(() => {})
    }, interval === '1m' ? 10000 : 20000)
    return () => clearInterval(id)
  }, [selected?.symbol, interval])

  const filtered = useMemo(() => {
    const term = q.trim().toUpperCase()
    return pairs.filter((p) => {
      if (onlyFavorites && !isFavorite(p.symbol)) return false
      if (!term) return true
      return p.symbol.includes(term) || p.baseAsset?.includes(term) || p.quoteAsset?.includes(term)
    })
  }, [pairs, q, onlyFavorites, isFavorite])

  const cycleSort = (column) => {
    if (column === 'pair') {
      setSort((s) => (s === 'name' ? 'name_desc' : 'name'))
    } else if (column === 'price') {
      setSort((s) => (s === 'price' ? 'price_asc' : 'price'))
    } else if (column === 'change') {
      setSort((s) => (s === 'change' ? 'change_asc' : 'change'))
    } else if (column === 'volume') {
      setSort('volume')
    }
  }

  const sortArrow = (column) => {
    let active = false
    let desc = true
    if (column === 'pair') {
      active = sort === 'name' || sort === 'name_desc'
      desc = sort === 'name_desc'
    } else if (column === 'price') {
      active = sort === 'price' || sort === 'price_asc'
      desc = sort === 'price'
    } else if (column === 'change') {
      active = sort === 'change' || sort === 'change_asc'
      desc = sort === 'change'
    } else if (column === 'volume') {
      active = sort === 'volume'
      desc = true
    }
    return (
      <span className={`col-sort ${active ? 'active' : ''}`} aria-hidden="true">
        {active ? (desc ? '▼' : '▲') : '⇅'}
      </span>
    )
  }

  const runAnalysis = async () => {
    if (!selected) return
    setShowAnalysis(true)
    setAnalysisLoading(true)
    setError('')
    try {
      const data = await api.getAnalysis(selected.symbol, interval === '1m' || interval === '5m' ? '15m' : interval)
      setAnalysis(data)
    } catch (e) {
      setError(e.message)
    } finally {
      setAnalysisLoading(false)
    }
  }

  return (
    <section className="page markets-page">
      <div className="page-head">
        <div>
          <h1>Piyasalar</h1>
          <p>Favoriler · sıralama · canlı grafik · isteğe bağlı teknik analiz</p>
        </div>
        <div className="actions">
          <select value={quote} onChange={(e) => setQuote(e.target.value)}>
            <option value="TRY">TRY</option>
            <option value="USDT">USDT</option>
            <option value="BTC">BTC</option>
            <option value="">Tümü</option>
          </select>
          <label className="toggle">
            <input
              type="checkbox"
              checked={onlyFavorites}
              onChange={(e) => setOnlyFavorites(e.target.checked)}
            />
            Favoriler
          </label>
          <input
            className="search"
            placeholder="Coin ara…"
            value={q}
            onChange={(e) => setQ(e.target.value)}
          />
        </div>
      </div>

      {error && <div className="state error">{error}</div>}

      <div className="markets-layout">
        <div className="pair-table-wrap">
          <table className="pair-table">
            <thead>
              <tr>
                <th className="fav-col" />
                <th className="sortable" onClick={() => cycleSort('pair')}>
                  Çift {sortArrow('pair')}
                </th>
                <th className="sortable" onClick={() => cycleSort('price')}>
                  Fiyat {sortArrow('price')}
                </th>
                <th className="sortable" onClick={() => cycleSort('change')}>
                  24s {sortArrow('change')}
                </th>
                <th className="sortable" onClick={() => cycleSort('volume')}>
                  Hacim {sortArrow('volume')}
                </th>
              </tr>
            </thead>
            <tbody>
              {loading && (
                <tr><td colSpan={5} className="state">Piyasalar yükleniyor…</td></tr>
              )}
              {!loading && filtered.map((p) => (
                <tr
                  key={p.symbol}
                  className={selected?.symbol === p.symbol ? 'active' : ''}
                  onClick={() => setSelected(p)}
                >
                  <td className="fav-col" onClick={(e) => e.stopPropagation()}>
                    <button
                      type="button"
                      className={`star-btn ${isFavorite(p.symbol) ? 'on' : ''}`}
                      title={isFavorite(p.symbol) ? 'Favoriden çıkar' : 'Favoriye ekle'}
                      onClick={() => toggleFavorite(p.symbol)}
                    >
                      ★
                    </button>
                  </td>
                  <td>
                    <strong>{p.baseAsset}</strong>
                    <span className="quote">/{p.quoteAsset}</span>
                  </td>
                  <td>{fmtPrice(p.lastPrice, p.quoteAsset || quote)}</td>
                  <td className={(p.priceChangePercent ?? 0) >= 0 ? 'up' : 'down'}>
                    {(p.priceChangePercent ?? 0).toFixed(2)}%
                  </td>
                  <td className="muted">{fmtVol(p.quoteVolume)}</td>
                </tr>
              ))}
              {!loading && !filtered.length && (
                <tr><td colSpan={5} className="state">Eşleşen çift yok</td></tr>
              )}
            </tbody>
          </table>
        </div>

        <div className="chart-panel">
          {!selected && <div className="state">Grafik için bir çift seç</div>}
          {selected && (
            <>
              <div className="chart-head">
                <div>
                  <h2>
                    {selected.symbol}{' '}
                    <span className="muted">({intervalLabel(interval)})</span>
                    <button
                      type="button"
                      className={`star-btn inline ${isFavorite(selected.symbol) ? 'on' : ''}`}
                      onClick={() => toggleFavorite(selected.symbol)}
                      title="Favori"
                    >
                      ★
                    </button>
                  </h2>
                  <div className="live-price">
                    <span className={(selected.priceChangePercent ?? 0) >= 0 ? 'up' : 'down'}>
                      {fmtPrice(livePrice ?? selected.lastPrice, selected.quoteAsset || quote)}
                    </span>
                    <span className={(selected.priceChangePercent ?? 0) >= 0 ? 'up' : 'down'}>
                      {(selected.priceChangePercent ?? 0).toFixed(2)}%
                    </span>
                    <span className="live-dot" title="Canlı yenileniyor" />
                  </div>
                </div>
                <div className="interval-group">
                  {INTERVALS.map((iv) => (
                    <button
                      key={iv}
                      className={interval === iv ? 'active' : ''}
                      onClick={() => setInterval_(iv)}
                      title={iv}
                    >
                      {intervalLabel(iv)}
                    </button>
                  ))}
                  <button className="btn analysis-btn" onClick={runAnalysis} disabled={analysisLoading}>
                    {analysisLoading ? 'Analiz…' : 'Teknik Analiz'}
                  </button>
                </div>
              </div>
              <div className="chart-stats">
                <span>Y: {fmtPrice(selected.highPrice, selected.quoteAsset || quote)}</span>
                <span>D: {fmtPrice(selected.lowPrice, selected.quoteAsset || quote)}</span>
                <span>Hacim: {fmtVol(selected.quoteVolume)}</span>
              </div>
              {chartLoading && !candles.length ? (
                <div className="state">Grafik yükleniyor…</div>
              ) : (
                <CandleChart candles={candles} height={360} />
              )}

              {showAnalysis && (
                <div className="analysis-panel">
                  <div className="analysis-head">
                    <h3>Teknik Analiz · {selected.symbol} ({intervalLabel(analysis?.interval || interval)})</h3>
                    <button type="button" className="linkish" onClick={() => setShowAnalysis(false)}>Kapat</button>
                  </div>
                  {analysisLoading && <div className="state">Analiz hesaplanıyor…</div>}
                  {analysis && !analysisLoading && (
                    <>
                      <p className="summary-tr">{analysis.summaryTr}</p>
                      <div className="metrics">
                        <div><label>RSI</label><strong>{fmtNum(analysis.rsi)}</strong></div>
                        <div><label>SMA9</label><strong>{fmtPrice(analysis.sma9, selected.quoteAsset || quote)}</strong></div>
                        <div><label>SMA21</label><strong>{fmtPrice(analysis.sma21, selected.quoteAsset || quote)}</strong></div>
                        <div><label>MACD</label><strong>{fmtNum(analysis.macd, 4)}</strong></div>
                        <div><label>Durum</label><strong>{analysis.trend || '—'}</strong></div>
                        <div><label>Skor</label><strong>{analysis.scoreLabel || '—'}</strong></div>
                      </div>
                      {(analysis.confirmThreshold || analysis.cancelThreshold) && (
                        <>
                          <h3>Teyit eşikleri</h3>
                          <ul className="signal-chips thresholds">
                            {analysis.confirmThreshold && (
                              <li><strong>Pozitif teyit:</strong> {analysis.confirmThreshold}</li>
                            )}
                            {analysis.cancelThreshold && (
                              <li><strong>Negatif iptal:</strong> {analysis.cancelThreshold}</li>
                            )}
                          </ul>
                        </>
                      )}
                      {analysis.signals?.filter((s) => !/^Pozitif teyit|^Negatif iptal/i.test(s)).length > 0 && (
                        <ul className="signal-chips">
                          {analysis.signals
                            .filter((s) => !/^Pozitif teyit|^Negatif iptal/i.test(s))
                            .map((s) => <li key={s}>{s}</li>)}
                        </ul>
                      )}
                    </>
                  )}
                </div>
              )}
            </>
          )}
        </div>
      </div>
    </section>
  )
}

function fmtVol(n) {
  if (n == null) return '—'
  if (n >= 1_000_000_000) return `${(n / 1_000_000_000).toFixed(2)}B`
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(2)}M`
  if (n >= 1_000) return `${(n / 1_000).toFixed(1)}K`
  return n.toFixed(0)
}
