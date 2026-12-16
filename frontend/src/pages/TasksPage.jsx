import { useState } from 'react'
import {
  ensureNotifyPermission,
  playAlertSound,
} from '../services/alerts'
import {
  DEFAULT_TASK_SETTINGS,
  readTaskSettings,
  writeTaskSettings,
} from '../services/taskSettings'

export default function TasksPage({ status, onRunNow }) {
  const [settings, setSettings] = useState(() => readTaskSettings())
  const [perm, setPerm] = useState(
    typeof Notification !== 'undefined' ? Notification.permission : 'unsupported'
  )
  const [savedFlash, setSavedFlash] = useState(false)

  const update = (patch) => {
    setSettings((prev) => {
      const next = { ...prev, ...patch }
      return next
    })
  }

  const updateTask = (key, patch) => {
    setSettings((prev) => ({
      ...prev,
      [key]: { ...prev[key], ...patch },
    }))
  }

  const save = () => {
    writeTaskSettings(settings)
    setSavedFlash(true)
    setTimeout(() => setSavedFlash(false), 1500)
  }

  const reset = () => {
    setSettings({ ...DEFAULT_TASK_SETTINGS })
    writeTaskSettings({ ...DEFAULT_TASK_SETTINGS })
  }

  const requestPerm = async () => {
    const result = await ensureNotifyPermission()
    setPerm(result)
  }

  return (
    <section className="page">
      <div className="page-head">
        <div>
          <h1>Task</h1>
          <p>Otomatik güncelleme · alım/satım uyarısı · ses aç/kapa</p>
        </div>
        <div className="actions">
          <button className="btn" onClick={save}>
            {savedFlash ? 'Kaydedildi' : 'Kaydet'}
          </button>
          <button className="btn btn-ghost" onClick={reset}>Sıfırla</button>
        </div>
      </div>

      <div className="tasks-grid">
        <div className="task-card">
          <h3>Uyarı ayarları</h3>
          <label className="toggle row">
            <input
              type="checkbox"
              checked={settings.soundEnabled}
              onChange={(e) => update({ soundEnabled: e.target.checked })}
            />
            Ses açık
          </label>
          <label className="toggle row">
            <input
              type="checkbox"
              checked={settings.browserNotify}
              onChange={(e) => update({ browserNotify: e.target.checked })}
            />
            Tarayıcı bildirimi
          </label>
          <div className="task-actions">
            <button className="btn btn-ghost" type="button" onClick={() => playAlertSound()}>
              Sesi dene
            </button>
            <button className="btn btn-ghost" type="button" onClick={requestPerm}>
              Bildirim izni ({perm})
            </button>
          </div>
        </div>

        <TaskConfig
          title="Haberler"
          description="RSS / Binance haberlerini yeniler. Yeni delist haberi = satım uyarısı."
          enabled={settings.news.enabled}
          intervalMin={settings.news.intervalMin}
          status={status?.news}
          onEnabled={(v) => updateTask('news', { enabled: v })}
          onInterval={(v) => updateTask('news', { intervalMin: v })}
          onRunNow={() => onRunNow?.('news')}
        />

        <TaskConfig
          title="Bildirimler"
          description="Teknik + haber sinyallerini tarar. Yeni AL/SAT gelince uyarır."
          enabled={settings.notifications.enabled}
          intervalMin={settings.notifications.intervalMin}
          status={status?.notifications}
          onEnabled={(v) => updateTask('notifications', { enabled: v })}
          onInterval={(v) => updateTask('notifications', { intervalMin: v })}
          onRunNow={() => onRunNow?.('notifications')}
        />

        <TaskConfig
          title="Oto Analiz"
          description="Favori veya tüm coinlerde teknik tarama. AL/SAT fırsatında uyarır."
          enabled={settings.autoAnalysis.enabled}
          intervalMin={settings.autoAnalysis.intervalMin}
          status={status?.autoAnalysis}
          onEnabled={(v) => updateTask('autoAnalysis', { enabled: v })}
          onInterval={(v) => updateTask('autoAnalysis', { intervalMin: v })}
          onRunNow={() => onRunNow?.('autoAnalysis')}
          extra={(
            <label className="field">
              <span>Tarama kapsamı</span>
              <select
                value={settings.autoAnalysis.mode}
                onChange={(e) => updateTask('autoAnalysis', { mode: e.target.value })}
              >
                <option value="favorites">Favoriler</option>
                <option value="all">Tüm coinler (TRY, hacme göre)</option>
              </select>
            </label>
          )}
        />
      </div>
    </section>
  )
}

function TaskConfig({
  title,
  description,
  enabled,
  intervalMin,
  status,
  onEnabled,
  onInterval,
  onRunNow,
  extra,
}) {
  return (
    <div className={`task-card ${enabled ? 'on' : ''}`}>
      <div className="task-card-head">
        <h3>{title}</h3>
        <label className="toggle">
          <input
            type="checkbox"
            checked={enabled}
            onChange={(e) => onEnabled(e.target.checked)}
          />
          Aktif
        </label>
      </div>
      <p className="task-desc">{description}</p>
      <label className="field">
        <span>Kaç dakikada bir?</span>
        <input
          type="number"
          min={1}
          max={180}
          value={intervalMin}
          onChange={(e) => onInterval(Number(e.target.value) || 1)}
        />
      </label>
      {extra}
      <div className="task-status">
        <span>{status?.running ? 'Çalışıyor…' : status?.lastOk === false ? 'Hata' : status?.lastRun ? 'Son çalıştırma OK' : 'Henüz çalışmadı'}</span>
        {status?.lastRun && <time>{formatDate(status.lastRun)}</time>}
        {enabled && (
          <span className="task-next">
            {status?.lastRun
              ? `Sonraki ~ ${formatDate(new Date(new Date(status.lastRun).getTime() + intervalMin * 60_000).toISOString())} (sekme açıkken)`
              : `Aktif · her ${intervalMin} dk (sekme açıkken, Kaydet sonrası)`}
          </span>
        )}
        {status?.lastError && <span className="err">{status.lastError}</span>}
      </div>
      <button className="btn btn-ghost" type="button" onClick={onRunNow} disabled={status?.running}>
        Şimdi çalıştır
      </button>
    </div>
  )
}

function formatDate(iso) {
  if (!iso) return '—'
  return new Date(iso).toLocaleString('tr-TR', {
    day: '2-digit',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  })
}
