import { useEffect, useMemo, useState } from 'react'
import { api } from '../services/api'
import { useFavorites } from '../hooks/useFavorites'
import { readAutoAnalysisCache, writeAutoAnalysisCache } from '../services/autoAnalysisCache'
import { ANALYSIS_INTERVALS, DEFAULT_ANALYSIS_INTERVAL, isNoisyInterval } from '../constants/analysis'
import AllocationPanel from '../components/AllocationPanel'
import { fmtNum, fmtPct, fmtPrice, intervalLabel, intervalTitle } from '../utils/format'

export default function AutoAnalysisPage() {
  const { favorites } = useFavorites()
  const cached = readAutoAnalysisCache()
  const [results, setResults] = useState(() => cached?.results || [])
  const [sideFilter, setSideFilter] = useState('')
  const [interval, setInterval_] = useState(() => cached?.interval || DEFAULT_ANALYSIS_INTERVAL)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [lastMode, setLastMode] = useState(() => cached?.mode || '')
  const [scannedHint, setScannedHint] = useState(() => {
    if (!cached?.scannedAt) return cached?.scannedHint || ''
    return `${cached.scannedHint || 'Son tarama'} · ${formatDate(cached.scannedAt)}`
  })
  const [selected, setSelected] = useState(() => (cached?.results?.length ? cached.results[0] : null))

  useEffect(() => {
    const apply = () => {
      const next = readAutoAnalysisCache()
      if (!next) return
      setResults(next.results || [])
      setLastMode(next.mode || '')
      setScannedHint(
        next.scannedAt
          ? `${next.scannedHint || 'Son tarama'} · ${formatDate(next.scannedAt)}`
          : (next.scannedHint || '')
      )
      setSelected((prev) => {
        if (!next.results?.length) return null
        if (prev && next.results.some((x) => x.symbol === prev.symbol && x.side === prev.side)) {
          return next.results.find((x) => x.symbol === prev.symbol && x.side === prev.side) || next.results[0]
        }
        return next.results[0]
      })
    }
    window.addEventListener('cryptopulse-auto-analysis-updated', apply)
    return () => window.removeEventListener('cryptopulse-auto-analysis-updated', apply)
  }, [])

  const runScan = async (mode) => {
    if (mode === 'favorites' && favorites.length === 0) {
      setError('Favori coin yok. Piyasalar sekmesinden yıldız ile favori ekle.')
      return
    }
    setLoading(true)
    setError('')
    setLastMode(mode)
    setSelected(null)
    try {
      const data = await api.autoScan({
        mode,
        symbols: mode === 'favorites' ? favorites : [],
        quote: 'TRY',
        interval,
        limit: mode === 'favorites' ? Math.max(favorites.length, 10) : 30,
      })
      const tf = intervalLabel(interval)
      const noise = isNoisyInterval(interval) ? ' · kısa vadeli/gürültülü' : ''
      const hint = mode === 'favorites'
        ? `${favorites.length} favori tarandı · ${data.length} fırsat/sinyal · ${tf}${noise}`
        : mode === 'buy'
          ? `Alım fırsatı ön filtre · ${data.length} aday · ${tf}${noise}`
          : `Hacme göre ilk 30 TRY çifti tarandı · ${data.length} fırsat/sinyal · ${tf}${noise}`
      writeAutoAnalysisCache({ results: data, mode, scannedHint: hint, interval })
      setResults(data)
      setScannedHint(`${hint} · ${formatDate(new Date().toISOString())}`)
      if (data.length) setSelected(data[0])
    } catch (e) {
      setError(e.message)
    } finally {
      setLoading(false)
    }
  }

  const filtered = useMemo(() => {
    if (!sideFilter) return results
    return results.filter((r) => r.side === sideFilter)
  }, [results, sideFilter])

  return (
    <section className="page">
      <div className="page-head">
        <div>
          <h1>Oto Analiz</h1>
          <p>
            Teknik tarama · ana periyot {intervalLabel(DEFAULT_ANALYSIS_INTERVAL)} (4 saat) ·
            yan periyot 1S (kısa vadeli / gürültülü)
          </p>
        </div>
        <div className="actions">
          <select
            value={interval}
            onChange={(e) => setInterval_(e.target.value)}
            title="Mum periyodu"
            disabled={loading}
          >
            {ANALYSIS_INTERVALS.map((iv) => (
              <option key={iv.value} value={iv.value}>
                {iv.label} — {iv.hint}
              </option>
            ))}
          </select>
          <button
            className="btn"
            disabled={loading}
            onClick={() => runScan('favorites')}
          >
            {loading && lastMode === 'favorites' ? 'Taranıyor…' : 'Favorileri analiz et'}
          </button>
          <button
            className="btn btn-ghost"
            disabled={loading}
            onClick={() => runScan('all')}
          >
            {loading && lastMode === 'all' ? 'Taranıyor…' : 'Tüm coinleri analiz et'}
          </button>
          <button
            className="btn"
            disabled={loading}
            onClick={() => runScan('buy')}
            title="Kapanmış 4S mumlarda SMA/RSI/MACD/hacim teyidi; yalnızca ALIM FIRSATI ve ALIM İZLEME listelenir"
          >
            {loading && lastMode === 'buy' ? 'Taranıyor…' : 'Alım fırsatı tara'}
          </button>
          <select value={sideFilter} onChange={(e) => setSideFilter(e.target.value)}>
            <option value="">Tümü</option>
            <option value="BUY">Alım</option>
            <option value="SELL">Satım</option>
            <option value="WATCH">İzle</option>
          </select>
        </div>
      </div>

      {scannedHint && <div className="state subtle">{scannedHint}</div>}
      {error && <div className="state error">{error}</div>}
      {loading && <div className="state">Grafikler inceleniyor, bu biraz sürebilir…</div>}

      <div className="split">
        <div className="signal-list">
          {!loading && !filtered.length && (
            <div className="state">
              {results.length
                ? 'Bu filtreye uygun sonuç yok.'
                : lastMode === 'buy' && scannedHint
                  ? 'Şu an alım şartlarını (ALIM FIRSATI / ALIM İZLEME) sağlayan coin yok. Sinyaller 4S mum kapanışında güncellenir.'
                  : 'Task Oto Analiz çalışınca sonuçlar burada görünür; veya yukarıdan tarama başlat.'}
            </div>
          )}
          {filtered.map((item) => {
            const iv = item.interval || interval || DEFAULT_ANALYSIS_INTERVAL
            return (
              <button
                key={`${item.symbol}-${item.side}-${item.reason?.slice(0, 24)}`}
                className={`signal-card ${selected?.symbol === item.symbol && selected?.side === item.side ? 'active' : ''} ${item.side.toLowerCase()}`}
                onClick={() => setSelected(item)}
              >
                <div className="signal-top">
                  <strong>{intervalTitle(item.symbol, iv)}</strong>
                  <span className={`pill ${item.side.toLowerCase()}`}>
                    {sideLabel(item.side)}
                  </span>
                </div>
                <div className="signal-type">{item.trend || sideTitle(item.side, item.reason)}</div>
                <p>{item.summaryTr || shortReason(item.reason)}</p>
                <div className="mini-metrics">
                  <span className={(item.changePercent24h ?? 0) >= 0 ? 'up' : 'down'}>
                    24s {fmtPct(item.changePercent24h)}
                  </span>
                  {item.rsi != null && <span>RSI {fmtNum(item.rsi)}</span>}
                  {item.scoreLabel && <span>Skor {item.scoreLabel}</span>}
                  {item.suggestBuyPct != null && item.suggestBuyPct > 0 && (
                    <span className="up">Alım ~%{item.suggestBuyPct}</span>
                  )}
                  {item.suggestSellPct != null && item.suggestSellPct > 0 && (
                    <span className="down">Satış ~%{item.suggestSellPct}</span>
                  )}
                </div>
              </button>
            )
          })}
        </div>

        <div className="signal-detail">
          {!selected && <div className="state">Detay için bir sonuç seç</div>}
          {selected && (
            <>
              <div className="detail-head">
                <h2>
                  {intervalTitle(selected.symbol, selected.interval || interval || DEFAULT_ANALYSIS_INTERVAL)}
                  {' — '}
                  {selected.trend || sideTitle(selected.side, selected.reason || selected.summaryTr)}
                </h2>
                <span className={`pill ${selected.side.toLowerCase()}`}>
                  {sideLabel(selected.side)}
                </span>
              </div>

              <div className="metrics">
                <div>
                  <label>Fiyat</label>
                  <strong>
                    {fmtPrice(selected.lastPrice, selected.quoteAsset || 'TRY')}
                    {' '}
                    <span className={(selected.changePercent24h ?? 0) >= 0 ? 'up' : 'down'}>
                      ({fmtPct(selected.changePercent24h)})
                    </span>
                  </strong>
                </div>
                <div><label>RSI</label><strong>{fmtNum(selected.rsi, 1)}</strong></div>
                <div><label>MACD</label><strong>{fmtNum(selected.macd, 4)}</strong></div>
                <div>
                  <label>SMA9</label>
                  <strong>{fmtPrice(selected.sma9, selected.quoteAsset || 'TRY')}</strong>
                </div>
                <div>
                  <label>SMA21</label>
                  <strong>{fmtPrice(selected.sma21, selected.quoteAsset || 'TRY')}</strong>
                </div>
                <div>
                  <label>Periyot</label>
                  <strong>{intervalLabel(selected.interval || interval || DEFAULT_ANALYSIS_INTERVAL)}</strong>
                </div>
                {selected.scoreLabel && (
                  <div>
                    <label>Skor</label>
                    <strong>{selected.scoreLabel}</strong>
                  </div>
                )}
              </div>

              <h3>Türkçe özet</h3>
              <p className="summary-tr">{selected.summaryTr}</p>

              <AllocationPanel
                buyPct={selected.suggestBuyPct}
                sellPct={selected.suggestSellPct}
                hint={selected.allocationHint}
                confirmThreshold={selected.confirmThreshold}
                cancelThreshold={selected.cancelThreshold}
              />

              {selected.signals?.filter((s) => !/^Pozitif teyit|^Negatif iptal|^ALOKASYON|^ALIM_PCT|^SATIM_PCT|^POZITIF|^NEGATIF/i.test(s)).length > 0 && (
                <>
                  <h3>Dikkat Edilmesi Gerekenler</h3>
                  <ul className="signal-chips attention-list">
                    {selected.signals
                      .filter((s) => !/^Pozitif teyit|^Negatif iptal|^ALOKASYON|^ALIM_PCT|^SATIM_PCT|^POZITIF|^NEGATIF/i.test(s))
                      .map((s) => <li key={s}>{s}</li>)}
                  </ul>
                </>
              )}
              <p className="reason-text muted">Not: Yatırım tavsiyesi değildir.</p>
            </>
          )}
        </div>
      </div>
    </section>
  )
}

function shortReason(reason) {
  if (!reason) return ''
  const cut = reason.split(/[.;]/)[0]?.trim()
  return cut && cut.length < 160 ? cut : `${(reason || '').slice(0, 140)}…`
}

function sideLabel(side) {
  if (side === 'BUY') return 'AL'
  if (side === 'WATCH') return 'İZLE'
  return 'SAT'
}

function sideTitle(side, reason = '') {
  const r = reason || ''
  if (side === 'BUY') {
    if (/güçlü alım teyidi|guclu alim teyidi|bull skor=4/i.test(r)) return 'GÜÇLÜ ALIM TEYİDİ'
    return 'ALIM FIRSATI'
  }
  if (side === 'WATCH') {
    if (/düşüş \/ yüksek risk|çöküş|olağanüstü|düşen bıçak/i.test(r)) return 'DÜŞÜŞ / YÜKSEK RİSK'
    if (/aşırı satım|oversold/i.test(r)) return 'AŞIRI SATIM UYARISI'
    if (/tepki\s*\/\s*ortalama|ortalama test/i.test(r)) return 'TEPKİ / ORTALAMA TEST'
    if (/ivme kaybı\s*\/\s*zayıf|zayıf görünüm/i.test(r)) return 'İVME KAYBI / ZAYIF GÖRÜNÜM'
    if (/alım izleme|toparlanma|bull skor/i.test(r)) return 'ALIM İZLEME'
    if (/kâr realizasyonu|dinlenme|kar realizasyonu/i.test(r)) return 'KÂR / DİNLENME'
    if (/satım uyarısı|satim uyarisi/i.test(r)) return 'SATIM UYARISI'
    return 'İZLE / İVME KAYBI'
  }
  if (/güçlü satım|guclu satim/i.test(r)) return 'GÜÇLÜ SATIM'
  return 'SATIM / RİSK'
}

function formatDate(iso) {
  if (!iso) return ''
  return new Date(iso).toLocaleString('tr-TR', {
    day: '2-digit',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  })
}
