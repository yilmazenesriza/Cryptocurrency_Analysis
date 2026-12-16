const BASE = '/api'

async function request(path, options = {}) {
  const res = await fetch(`${BASE}${path}`, {
    headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
    ...options,
  })
  if (!res.ok) {
    const text = await res.text()
    throw new Error(friendlyHttpError(res.status, text))
  }
  return res.json()
}

function friendlyHttpError(status, text) {
  const raw = (text || '').trim()
  if (status === 504 || /504 Gateway Time-out/i.test(raw)) {
    return 'Sunucu zaman aşımı (504). Tarama uzun sürdü — tekrar dene veya kapsamı küçült.'
  }
  if (status === 502 || /502 Bad Gateway/i.test(raw)) {
    return 'Backend yanıt vermedi (502). Biraz sonra tekrar dene.'
  }
  if (raw.startsWith('<') || raw.toLowerCase().includes('<html')) {
    return `HTTP ${status}`
  }
  try {
    const json = JSON.parse(raw)
    return json.message || json.error || raw.slice(0, 240)
  } catch {
    return raw.slice(0, 240) || `HTTP ${status}`
  }
}

export const api = {
  health: () => request('/health'),
  getNews: (delistOnly = false) => request(`/news?delistOnly=${delistOnly}&limit=200`),
  refreshNews: () => request('/news/refresh', { method: 'POST' }),
  deleteNews: (id) => request(`/news/${id}`, { method: 'DELETE' }),
  deleteAllNews: () => request('/news', { method: 'DELETE' }),
  getNotifications: (side) =>
    request(`/notifications?limit=200${side ? `&side=${side}` : ''}`),
  unreadCount: () => request('/notifications/unread-count'),
  markRead: (id) => request(`/notifications/${id}/read`, { method: 'POST' }),
  deleteNotification: (id) => request(`/notifications/${id}`, { method: 'DELETE' }),
  deleteAllNotifications: () => request('/notifications', { method: 'DELETE' }),
  scanSignals: () => request('/notifications/scan', { method: 'POST' }),
  getMarkets: (quote = 'TRY', sort = 'change') =>
    request(`/markets?quote=${encodeURIComponent(quote)}&sort=${sort}`),
  getPair: (symbol) => request(`/markets/${encodeURIComponent(symbol)}`),
  getCandles: (symbol, interval = '15m', limit = 200) =>
    request(`/markets/${encodeURIComponent(symbol)}/candles?interval=${interval}&limit=${limit}`),
  getAnalysis: (symbol, interval = '4h') =>
    request(`/markets/${encodeURIComponent(symbol)}/analysis?interval=${interval}`),
  autoScan: (body) =>
    request('/markets/auto-scan', { method: 'POST', body: JSON.stringify(body || {}) }),
  refreshMarkets: () => request('/markets/refresh', { method: 'POST' }),
}
