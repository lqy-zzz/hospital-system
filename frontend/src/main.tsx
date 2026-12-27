import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { get, type User } from './api'
import Login from './pages/login/Login'
import Shell from './layouts/Shell'
import './style.css'

function App() {
  const [user, setUser] = useState<User | null>(null)
  const [loading, setLoading] = useState(!!sessionStorage.getItem('his.token'))
  function logout() {
    sessionStorage.removeItem('his.token')
    setUser(null)
  }
  useEffect(() => {
    window.addEventListener('his:expired', logout)
    if (sessionStorage.getItem('his.token')) {
      get<User>('/auth/me')
        .then(setUser)
        .catch(logout)
        .finally(() => setLoading(false))
    }
    return () => window.removeEventListener('his:expired', logout)
  }, [])
  if (loading) return <p className="p-10">正在验证登录信息…</p>
  return user ? <Shell user={user} logout={logout} /> : <Login onLogin={setUser} />
}
createRoot(document.getElementById('root')!).render(<App />)
