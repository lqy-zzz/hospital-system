import { useCallback, useEffect, useRef, useState } from 'react'
import { RefreshCw } from 'lucide-react'
import { get, post } from '../api'

export function useFlow<T>(path: string | null) {
  const [data, set] = useState<T>(),
    [error, fail] = useState(''),
    [busy, lock] = useState(false),
    [notice, show] = useState('')
  const version = useRef(0)
  const refresh = useCallback(async () => {
    if (!path) return
    const n = ++version.current
    try {
      const result = await get<T>(path)
      if (version.current === n) {
        set(result)
        fail('')
      }
    } catch (e) {
      if (version.current === n) {
        fail((e as Error).message)
        set(undefined)
      }
    }
  }, [path])
  useEffect(() => {
    void refresh()
    function update() {
      if (!document.hidden) void refresh()
    }
    const timer = setInterval(update, 10000)
    window.addEventListener('focus', update)
    document.addEventListener('visibilitychange', update)
    return () => {
      version.current++
      clearInterval(timer)
      window.removeEventListener('focus', update)
      document.removeEventListener('visibilitychange', update)
    }
  }, [refresh])
  async function submit(url: string, body: unknown, message: string) {
    lock(true)
    show('')
    try {
      await post(url, body)
      show(message)
      await refresh()
      return true
    } catch (e) {
      await refresh()
      fail((e as Error).message)
      return false
    } finally {
      lock(false)
    }
  }
  return {
    data,
    busy,
    submit,
    refresh,
    error,
    header: (title: string, description: string) => (
      <>
        <div className="linehead mb-5">
          <div>
            <h1>{title}</h1>
            <p className="hint mt-1">{description}</p>
          </div>
          <button className="outline-btn" disabled={busy} onClick={refresh}>
            <RefreshCw size={16} />
            刷新
          </button>
        </div>
        {error && <p role="alert">{error}</p>}
        {notice && <p role="status">{notice}</p>}
        {data === undefined && !error && <p>正在加载…</p>}
      </>
    ),
  }
}

export function stamp(date?: string) {
  return date?.replace('T', ' ').slice(0, 16)
}
