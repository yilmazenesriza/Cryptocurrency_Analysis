const ALERT_LOG_KEY = 'cryptopulse_alert_log'
const SEEN_KEY = 'cryptopulse_alert_seen'

export function playAlertSound() {
  try {
    const Ctx = window.AudioContext || window.webkitAudioContext
    if (!Ctx) return
    const ctx = new Ctx()
    const now = ctx.currentTime

    const beep = (freq, start, dur) => {
      const osc = ctx.createOscillator()
      const gain = ctx.createGain()
      osc.type = 'sine'
      osc.frequency.value = freq
      gain.gain.setValueAtTime(0.0001, now + start)
      gain.gain.exponentialRampToValueAtTime(0.18, now + start + 0.02)
      gain.gain.exponentialRampToValueAtTime(0.0001, now + start + dur)
      osc.connect(gain)
      gain.connect(ctx.destination)
      osc.start(now + start)
      osc.stop(now + start + dur + 0.02)
    }

    beep(880, 0, 0.12)
    beep(1175, 0.16, 0.14)
    setTimeout(() => ctx.close().catch(() => {}), 800)
  } catch {
    // ignore audio failures
  }
}

export async function ensureNotifyPermission() {
  if (!('Notification' in window)) return 'unsupported'
  if (Notification.permission === 'granted') return 'granted'
  if (Notification.permission === 'denied') return 'denied'
  return Notification.requestPermission()
}

export function pushBrowserNotify({ title, body, tag }) {
  if (!('Notification' in window) || Notification.permission !== 'granted') return
  try {
    const n = new Notification(title, {
      body,
      tag: tag || `cryptopulse-${Date.now()}`,
      silent: true,
    })
    setTimeout(() => n.close(), 8000)
  } catch {
    // ignore
  }
}

export function readAlertLog() {
  try {
    const raw = localStorage.getItem(ALERT_LOG_KEY)
    const parsed = raw ? JSON.parse(raw) : []
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

export function appendAlertLog(entry) {
  const list = readAlertLog()
  const next = [{ id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`, ...entry }, ...list].slice(0, 80)
  localStorage.setItem(ALERT_LOG_KEY, JSON.stringify(next))
  window.dispatchEvent(new CustomEvent('cryptopulse-alerts-updated'))
  return next
}

export function readSeenIds(bucket) {
  try {
    const raw = localStorage.getItem(SEEN_KEY)
    const all = raw ? JSON.parse(raw) : {}
    const set = all?.[bucket]
    return new Set(Array.isArray(set) ? set : [])
  } catch {
    return new Set()
  }
}

export function writeSeenIds(bucket, ids) {
  try {
    const raw = localStorage.getItem(SEEN_KEY)
    const all = raw ? JSON.parse(raw) : {}
    all[bucket] = [...ids].slice(-300)
    localStorage.setItem(SEEN_KEY, JSON.stringify(all))
  } catch {
    // ignore
  }
}

export function emitAlert({ source, side, symbol, reason, soundEnabled, browserNotify }) {
  const title = side === 'BUY'
    ? `Alım fırsatı · ${symbol}`
    : side === 'WATCH'
      ? `İzle / temkin · ${symbol}`
      : `Satım uyarısı · ${symbol}`
  const body = reason || `${source} taramasında yeni sinyal`
  appendAlertLog({
    at: new Date().toISOString(),
    source,
    side,
    symbol,
    reason: body,
  })
  if (browserNotify) pushBrowserNotify({ title, body, tag: `${source}-${symbol}-${side}` })
  if (soundEnabled) playAlertSound()
}
