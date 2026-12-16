import { NavLink, Route, Routes } from 'react-router-dom'
import { useEffect, useState } from 'react'
import NewsPage from './pages/NewsPage'
import NotificationsPage from './pages/NotificationsPage'
import MarketsPage from './pages/MarketsPage'
import AutoAnalysisPage from './pages/AutoAnalysisPage'
import TasksPage from './pages/TasksPage'
import { api } from './services/api'
import { useTaskScheduler } from './hooks/useTaskScheduler'

export default function App() {
  const [unread, setUnread] = useState(0)
  const { status, runNews, runNotifications, runAutoAnalysis } = useTaskScheduler()

  useEffect(() => {
    const load = () => api.unreadCount().then((r) => setUnread(r.count)).catch(() => {})
    load()
    const id = setInterval(load, 60000)
    return () => clearInterval(id)
  }, [])

  const runNow = (key) => {
    if (key === 'news') runNews()
    if (key === 'notifications') runNotifications()
    if (key === 'autoAnalysis') runAutoAnalysis()
  }

  return (
    <div className="app">
      <div className="bg-glow" aria-hidden="true" />
      <header className="topbar">
        <div className="brand-block">
          <span className="brand">CryptoPulse</span>
          <span className="brand-sub">TR</span>
        </div>
        <nav className="nav">
          <NavLink to="/" end>Piyasalar</NavLink>
          <NavLink to="/oto-analiz">Oto Analiz</NavLink>
          <NavLink to="/haberler">Haberler</NavLink>
          <NavLink to="/bildirimler">
            Bildirimler
            {unread > 0 && <span className="badge">{unread}</span>}
          </NavLink>
          <NavLink to="/task">Task</NavLink>
        </nav>
      </header>

      <main className="main">
        <Routes>
          <Route path="/" element={<MarketsPage />} />
          <Route path="/oto-analiz" element={<AutoAnalysisPage />} />
          <Route path="/haberler" element={<NewsPage />} />
          <Route path="/bildirimler" element={<NotificationsPage onRead={() =>
            api.unreadCount().then((r) => setUnread(r.count)).catch(() => {})
          } />} />
          <Route path="/task" element={<TasksPage status={status} onRunNow={runNow} />} />
        </Routes>
      </main>

      <footer className="footer">
        Binance TR verisi · Yatırım tavsiyesi değildir · Riskleri siz üstlenirsiniz
      </footer>
    </div>
  )
}
