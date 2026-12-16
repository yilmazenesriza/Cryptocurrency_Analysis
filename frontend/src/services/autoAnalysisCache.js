const KEY = 'cryptopulse_auto_analysis_last'

export function readAutoAnalysisCache() {
  try {
    const raw = localStorage.getItem(KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    if (!parsed || !Array.isArray(parsed.results)) return null
    return parsed
  } catch {
    return null
  }
}

export function writeAutoAnalysisCache({ results, mode, scannedHint }) {
  const payload = {
    results: results || [],
    mode: mode || '',
    scannedHint: scannedHint || '',
    scannedAt: new Date().toISOString(),
  }
  localStorage.setItem(KEY, JSON.stringify(payload))
  window.dispatchEvent(new Event('cryptopulse-auto-analysis-updated'))
  return payload
}
