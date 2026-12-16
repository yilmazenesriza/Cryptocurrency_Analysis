/**
 * Parses analysisDetail into structured UI blocks.
 * Supports JSON payload (preferred) and legacy tagged prose (even single-line).
 * Never leaves raw ALOKASYON:/ALIM_PCT: keys in attention.
 */

const TAGS = ['ALOKASYON', 'ALIM_PCT', 'SATIM_PCT', 'POZITIF_TEYIT', 'NEGATIF_IPTAL']

export function parseDetailBlocks(detail) {
  const empty = {
    confirm: '',
    cancel: '',
    attention: [],
    buyPct: null,
    sellPct: null,
    allocHint: '',
  }
  if (!detail || typeof detail !== 'string') return empty

  const text = detail.replace(/\r\n/g, '\n').trim()
  if (!text) return empty

  // Preferred: JSON blob from backend
  if (text.startsWith('{')) {
    try {
      const j = JSON.parse(text)
      return {
        confirm: j.confirm || j.confirmThreshold || '',
        cancel: j.cancel || j.cancelThreshold || '',
        attention: Array.isArray(j.attention)
          ? j.attention.filter((a) => typeof a === 'string' && a.trim() && !isMetaLine(a))
          : [],
        buyPct: numOrNull(j.buyPct ?? j.suggestBuyPct),
        sellPct: numOrNull(j.sellPct ?? j.suggestSellPct),
        allocHint: j.allocHint || j.allocationHint || '',
      }
    } catch {
      /* fall through to tag parser */
    }
  }

  const hasTags = TAGS.some((t) => new RegExp(`${t}\\s*:`, 'i').test(text))
  if (!hasTags) {
    return {
      ...empty,
      attention: splitSentences(text).filter((s) => !isMetaLine(s)),
    }
  }

  const out = { ...empty }

  // Numbers only for pct tags (avoids swallowing following prose)
  const buyM = text.match(/ALIM_PCT\s*:\s*(-?\d+)/i)
  const sellM = text.match(/SATIM_PCT\s*:\s*(-?\d+)/i)
  if (buyM) out.buyPct = Number(buyM[1])
  if (sellM) out.sellPct = Number(sellM[1])

  out.allocHint = captureUntilNextTag(text, 'ALOKASYON')
  out.confirm = captureUntilNextTag(text, 'POZITIF_TEYIT')
  out.cancel = captureUntilNextTag(text, 'NEGATIF_IPTAL')

  // Strip all tagged segments, keep leftover prose as attention
  let rest = text
  rest = rest.replace(/ALOKASYON\s*:[^\n]*?(?=\s*(?:ALIM_PCT|SATIM_PCT|POZITIF_TEYIT|NEGATIF_IPTAL)\s*:|$)/gi, ' ')
  // Also handle single-line: remove from TAG to next TAG
  for (const key of TAGS) {
    if (key === 'ALIM_PCT' || key === 'SATIM_PCT') {
      rest = rest.replace(new RegExp(`${key}\\s*:\\s*-?\\d+`, 'gi'), ' ')
    } else {
      rest = rest.replace(
        new RegExp(`${key}\\s*:[\\s\\S]*?(?=\\s*(?:${TAGS.join('|')})\\s*:|$)`, 'gi'),
        ' ',
      )
    }
  }
  rest = rest.replace(/\s+/g, ' ').trim()
  out.attention = splitSentences(rest).filter((s) => s.length > 8 && !isMetaLine(s))
  return out
}

function captureUntilNextTag(text, key) {
  const re = new RegExp(
    `${key}\\s*:\\s*([\\s\\S]*?)(?=\\s*(?:${TAGS.join('|')})\\s*:|$)`,
    'i',
  )
  const m = text.match(re)
  return m ? m[1].replace(/\s+/g, ' ').trim() : ''
}

function splitSentences(text) {
  if (!text) return []
  return text
    .split(/(?<=[.!?])\s+/)
    .map((s) => s.trim())
    .filter(Boolean)
}

function isMetaLine(s) {
  return /^(ALOKASYON|ALIM_PCT|SATIM_PCT|POZITIF_TEYIT|NEGATIF_IPTAL|Pozitif teyit|Negatif iptal)\b/i.test(
    String(s || '').trim(),
  )
}

function numOrNull(v) {
  if (v == null || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
