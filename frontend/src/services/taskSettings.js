const KEY = 'cryptopulse_tasks'

export const DEFAULT_TASK_SETTINGS = {
  soundEnabled: true,
  browserNotify: true,
  news: { enabled: false, intervalMin: 15 },
  notifications: { enabled: false, intervalMin: 10 },
  autoAnalysis: { enabled: false, intervalMin: 30, mode: 'favorites' },
}

function clampMin(n, fallback) {
  const v = Number(n)
  if (!Number.isFinite(v)) return fallback
  return Math.min(180, Math.max(1, Math.round(v)))
}

export function readTaskSettings() {
  try {
    const raw = localStorage.getItem(KEY)
    if (!raw) return { ...DEFAULT_TASK_SETTINGS }
    const parsed = JSON.parse(raw)
    return {
      soundEnabled: parsed.soundEnabled !== false,
      browserNotify: parsed.browserNotify !== false,
      news: {
        enabled: !!parsed.news?.enabled,
        intervalMin: clampMin(parsed.news?.intervalMin, 15),
      },
      notifications: {
        enabled: !!parsed.notifications?.enabled,
        intervalMin: clampMin(parsed.notifications?.intervalMin, 10),
      },
      autoAnalysis: {
        enabled: !!parsed.autoAnalysis?.enabled,
        intervalMin: clampMin(parsed.autoAnalysis?.intervalMin, 30),
        mode: parsed.autoAnalysis?.mode === 'all' ? 'all' : 'favorites',
      },
    }
  } catch {
    return { ...DEFAULT_TASK_SETTINGS }
  }
}

export function writeTaskSettings(settings) {
  localStorage.setItem(KEY, JSON.stringify(settings))
  window.dispatchEvent(new CustomEvent('cryptopulse-tasks-updated', { detail: settings }))
}

export function readFavorites() {
  try {
    const raw = localStorage.getItem('cryptopulse_favorites')
    const parsed = raw ? JSON.parse(raw) : []
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}
