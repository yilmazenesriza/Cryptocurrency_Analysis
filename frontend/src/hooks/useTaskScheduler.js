import { useCallback, useEffect, useRef, useState } from 'react'
import { api } from '../services/api'
import { emitAlert, readSeenIds, writeSeenIds } from '../services/alerts'
import { writeAutoAnalysisCache } from '../services/autoAnalysisCache'
import { readFavorites, readTaskSettings } from '../services/taskSettings'

function ms(min) {
  return Math.max(1, Number(min) || 1) * 60 * 1000
}

function hasSeed(bucket) {
  return localStorage.getItem(`cryptopulse_seeded_${bucket}`) === '1'
}

function markSeeded(bucket) {
  localStorage.setItem(`cryptopulse_seeded_${bucket}`, '1')
}

export function useTaskScheduler() {
  const [settings, setSettings] = useState(() => readTaskSettings())
  const [status, setStatus] = useState({
    news: { lastRun: null, lastOk: null, lastError: null, running: false },
    notifications: { lastRun: null, lastOk: null, lastError: null, running: false },
    autoAnalysis: { lastRun: null, lastOk: null, lastError: null, running: false },
  })
  const settingsRef = useRef(settings)
  const runningRef = useRef({ news: false, notifications: false, autoAnalysis: false })

  useEffect(() => {
    settingsRef.current = settings
  }, [settings])

  useEffect(() => {
    const onUpdate = () => setSettings(readTaskSettings())
    window.addEventListener('cryptopulse-tasks-updated', onUpdate)
    window.addEventListener('storage', onUpdate)
    return () => {
      window.removeEventListener('cryptopulse-tasks-updated', onUpdate)
      window.removeEventListener('storage', onUpdate)
    }
  }, [])

  const patchStatus = useCallback((key, patch) => {
    setStatus((prev) => ({ ...prev, [key]: { ...prev[key], ...patch } }))
  }, [])

  const runNews = useCallback(async () => {
    if (runningRef.current.news) return
    runningRef.current.news = true
    patchStatus('news', { running: true, lastError: null })
    try {
      await api.refreshNews()
      const news = await api.getNews(false)
      const bucket = 'news-delist'
      const seen = readSeenIds(bucket)
      const cfg = settingsRef.current

      if (!hasSeed(bucket)) {
        news.filter((x) => x.delistRelated).forEach((x) => seen.add(`news-${x.id}`))
        writeSeenIds(bucket, seen)
        markSeeded(bucket)
      } else {
        const fresh = []
        for (const item of news) {
          const id = `news-${item.id}`
          if (item.delistRelated && !seen.has(id)) {
            seen.add(id)
            fresh.push(item)
          }
        }
        writeSeenIds(bucket, seen)
        for (const item of fresh.slice(0, 3)) {
          emitAlert({
            source: 'Haberler',
            side: 'SELL',
            symbol: 'DELIST',
            reason: item.title,
            soundEnabled: cfg.soundEnabled,
            browserNotify: cfg.browserNotify,
          })
        }
      }
      patchStatus('news', { lastRun: new Date().toISOString(), lastOk: true, running: false })
    } catch (e) {
      patchStatus('news', {
        lastRun: new Date().toISOString(),
        lastOk: false,
        lastError: e.message,
        running: false,
      })
    } finally {
      runningRef.current.news = false
    }
  }, [patchStatus])

  const runNotifications = useCallback(async () => {
    if (runningRef.current.notifications) return
    runningRef.current.notifications = true
    patchStatus('notifications', { running: true, lastError: null })
    try {
      await api.scanSignals()
      const list = await api.getNotifications()
      const bucket = 'notifications'
      const seen = readSeenIds(bucket)
      const cfg = settingsRef.current

      if (!hasSeed(bucket)) {
        list.forEach((x) => seen.add(`sig-${x.id}`))
        writeSeenIds(bucket, seen)
        markSeeded(bucket)
      } else {
        const fresh = []
        for (const item of list) {
          const id = `sig-${item.id}`
          if (!seen.has(id) && (item.side === 'BUY' || item.side === 'SELL' || item.side === 'WATCH')) {
            seen.add(id)
            fresh.push(item)
          }
        }
        writeSeenIds(bucket, seen)
        for (const item of fresh.slice(0, 5)) {
          emitAlert({
            source: 'Bildirimler',
            side: item.side,
            symbol: item.symbol,
            reason: item.summaryTr || item.reason,
            soundEnabled: cfg.soundEnabled,
            browserNotify: cfg.browserNotify,
          })
        }
      }
      patchStatus('notifications', { lastRun: new Date().toISOString(), lastOk: true, running: false })
    } catch (e) {
      patchStatus('notifications', {
        lastRun: new Date().toISOString(),
        lastOk: false,
        lastError: e.message,
        running: false,
      })
    } finally {
      runningRef.current.notifications = false
    }
  }, [patchStatus])

  const runAutoAnalysis = useCallback(async () => {
    if (runningRef.current.autoAnalysis) return
    runningRef.current.autoAnalysis = true
    patchStatus('autoAnalysis', { running: true, lastError: null })
    try {
      const cfg = settingsRef.current
      const mode = cfg.autoAnalysis.mode || 'favorites'
      const favorites = readFavorites()
      if (mode === 'favorites' && favorites.length === 0) {
        patchStatus('autoAnalysis', {
          lastRun: new Date().toISOString(),
          lastOk: true,
          lastError: 'Favori yok — Piyasalar’dan favori ekle',
          running: false,
        })
        return
      }

      const results = await api.autoScan({
        mode,
        symbols: mode === 'favorites' ? favorites : [],
        quote: 'TRY',
        interval: '4h',
        limit: mode === 'favorites' ? Math.max(favorites.length, 10) : 25,
      })

      writeAutoAnalysisCache({
        results,
        mode,
        interval: '4h',
        scannedHint: mode === 'favorites'
          ? `${favorites.length} favori tarandı · ${results.length} fırsat/sinyal · 4S (Task)`
          : `Hacme göre ilk 25 TRY çifti tarandı · ${results.length} fırsat/sinyal · 4S (Task)`,
      })

      const bucket = 'auto-analysis'
      const seen = readSeenIds(bucket)
      const keyOf = (item) => `auto-${item.symbol}-${item.side}-${(item.reason || '').slice(0, 40)}`

      if (!hasSeed(bucket)) {
        results.forEach((x) => seen.add(keyOf(x)))
        writeSeenIds(bucket, seen)
        markSeeded(bucket)
      } else {
        const fresh = []
        for (const item of results) {
          const id = keyOf(item)
          if (!seen.has(id)) {
            seen.add(id)
            fresh.push(item)
          }
        }
        writeSeenIds(bucket, seen)
        for (const item of fresh.slice(0, 5)) {
          emitAlert({
            source: 'Oto Analiz',
            side: item.side,
            symbol: item.symbol,
            reason: item.summaryTr || item.reason,
            soundEnabled: cfg.soundEnabled,
            browserNotify: cfg.browserNotify,
          })
        }
      }
      patchStatus('autoAnalysis', { lastRun: new Date().toISOString(), lastOk: true, lastError: null, running: false })
    } catch (e) {
      patchStatus('autoAnalysis', {
        lastRun: new Date().toISOString(),
        lastOk: false,
        lastError: e.message,
        running: false,
      })
    } finally {
      runningRef.current.autoAnalysis = false
    }
  }, [patchStatus])

  useEffect(() => {
    const timers = []

    const schedule = (enabled, intervalMin, runner) => {
      if (!enabled) return
      timers.push(setTimeout(runner, 5000))
      timers.push(setInterval(runner, ms(intervalMin)))
    }

    schedule(settings.news.enabled, settings.news.intervalMin, runNews)
    schedule(settings.notifications.enabled, settings.notifications.intervalMin, runNotifications)
    schedule(settings.autoAnalysis.enabled, settings.autoAnalysis.intervalMin, runAutoAnalysis)

    return () => {
      timers.forEach((id) => {
        clearTimeout(id)
        clearInterval(id)
      })
    }
  }, [settings, runNews, runNotifications, runAutoAnalysis])

  return { settings, status, runNews, runNotifications, runAutoAnalysis }
}
