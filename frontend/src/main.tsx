import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { ApiError, get, type User } from './api'
import Login from './pages/login/Login'
import Shell from './layouts/Shell'
import { Brand } from './layouts/Brand'
import './style.css'
import './clinical.css'

function App() {
  const [user, setUser] = useState<User | null>(null)
  const [loading, setLoading] = useState(!!sessionStorage.getItem('his.token'))
  const [problem, setProblem] = useState('')
  function logout() {
    sessionStorage.removeItem('his.token')
    setProblem('')
    setUser(null)
  }

  async function restore() {
    const token = sessionStorage.getItem('his.token')
    setProblem('')
    setLoading(!!token)
    if (!token) return
    try {
      const me = await get<User>('/auth/me')
      if (sessionStorage.getItem('his.token') === token) setUser(me)
    } catch (error) {
      // 仅拦截器能判定 401 是否属于当前会话。网络错误和 403 不能清除令牌。
      if (sessionStorage.getItem('his.token') === token) {
        setProblem(
          error instanceof ApiError && error.code === 403
            ? '当前账号无权读取登录信息，请核对权限或切换账号。'
            : '暂时无法验证登录信息，请检查网络或稍后重试。',
        )
      }
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    // 失效事件触发前拦截器已删除对应令牌，无需再次删除。
    function expired() {
      setUser(null)
      setProblem('')
    }
    window.addEventListener('his:expired', expired)
    void restore()
    return () => window.removeEventListener('his:expired', expired)
  }, [])
  if (loading) return <p className="p-10">正在验证登录信息…</p>
  if (problem) {
    return (
      <main className="grid min-h-screen place-items-center p-5">
        <section className="panel w-full max-w-md">
          <Brand />
          <h1 className="mt-6 text-xl font-semibold">登录验证未完成</h1>
          <p role="alert" className="my-4 text-slate-600">
            {problem}
          </p>
          <div className="flex gap-3">
            <button className="primary" onClick={restore}>
              重新验证
            </button>
            <button className="outline-btn shrink-0" onClick={logout}>
              切换账号
            </button>
          </div>
        </section>
      </main>
    )
  }
  return user ? <Shell user={user} logout={logout} /> : <Login onLogin={setUser} />
}
createRoot(document.getElementById('root')!).render(<App />)
