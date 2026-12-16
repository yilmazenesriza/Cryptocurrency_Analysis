/** Ana / varsayılan mum periyodu — gürültü-sinyal dengesi için 4 saat. */
export const DEFAULT_ANALYSIS_INTERVAL = '4h'

/** Yan periyot: kısa vadeli zamanlama (yüksek gürültü). */
export const SHORT_ANALYSIS_INTERVAL = '1h'

export const ANALYSIS_INTERVALS = [
  { value: DEFAULT_ANALYSIS_INTERVAL, label: '4S', hint: 'Ana periyot (önerilen)' },
  { value: SHORT_ANALYSIS_INTERVAL, label: '1S', hint: 'Kısa vadeli / yüksek gürültü' },
]

export function isNoisyInterval(interval) {
  return interval === SHORT_ANALYSIS_INTERVAL || interval === '15m' || interval === '5m' || interval === '1m'
}
