/** Binance interval → TR trading shorthand (D=dakika, S=saat, G=gün). */
export function intervalLabel(interval) {
  if (!interval) return ''
  const map = {
    '1m': '1D',
    '3m': '3D',
    '5m': '5D',
    '15m': '15D',
    '30m': '30D',
    '1h': '1S',
    '2h': '2S',
    '4h': '4S',
    '6h': '6S',
    '12h': '12S',
    '1d': '1G',
    '1w': '1H',
  }
  return map[interval] || String(interval).toUpperCase()
}

export function intervalTitle(symbol, interval) {
  const label = intervalLabel(interval)
  return label ? `${symbol} (${label})` : symbol
}

/**
 * TRY (and similar) prices: avoid long tails like 71.431,66666667 → 71.431,67
 * Small alts keep a few more digits.
 */
export function fmtPrice(n, quote = 'TRY') {
  if (n == null || Number.isNaN(Number(n))) return '—'
  const v = Number(n)
  const abs = Math.abs(v)
  const tryLike = !quote || /TRY|USDT|USD|EUR/i.test(quote)

  let digits
  if (tryLike) {
    digits = abs >= 1 ? 2 : abs >= 0.01 ? 4 : 6
  } else {
    digits = abs >= 1 ? 4 : 8
  }

  return v.toLocaleString('tr-TR', {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  })
}

export function fmtNum(n, digits = 1) {
  if (n == null || Number.isNaN(Number(n))) return '—'
  return Number(n).toLocaleString('tr-TR', {
    minimumFractionDigits: 0,
    maximumFractionDigits: digits,
  })
}

/** Turkish trading style: +%2,85 / -%5,88 */
export function fmtPct(n, digits = 2) {
  if (n == null || Number.isNaN(Number(n))) return '—'
  const v = Number(n)
  const body = Math.abs(v).toLocaleString('tr-TR', {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  })
  if (v > 0) return `+%${body}`
  if (v < 0) return `-%${body}`
  return `%${body}`
}
