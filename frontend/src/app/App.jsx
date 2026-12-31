import { lazy, Suspense, useEffect, useState } from 'react'
import { loadSession } from '../shared/api/api'
import Brand from '../shared/components/Brand'
import Login from '../features/auth/Login'

const demoKey = 'devpartner.preview'

// Load the profile tools, chat and WebRTC only after the session check.
const Workspace = lazy(() => import('./Workspace').catch(() => ({ default: WorkspaceUnavailable })))

function WorkspaceUnavailable() {
  return <main className="center"><p role="alert">Could not load your workspace. <a href={location.href}>Reload</a></p></main>
}

// Offer a retry while the original session check continues on a slow connection.
function SessionLoading() {
  const [slow, setSlow] = useState(false)
  useEffect(() => {
    const timer = setTimeout(() => setSlow(true), 7000)
    return () => clearTimeout(timer)
  }, [])
  return <main className="center">
    <div>
      <Brand />
      {slow && <p role="status">Still connecting to DevPartner. <a href={location.href}>Try again</a></p>}
    </div>
  </main>
}

export default function App() {
  const [session, setSession] = useState(null)

  useEffect(() => {
    loadSession().then(data => {
      if (import.meta.env.DEV && !data.user && sessionStorage.getItem(demoKey)) {
        data.user = JSON.parse(sessionStorage.getItem(demoKey))
      }
      setSession(data)
    }).catch(() => setSession({ providers: {}, offline: true }))
  }, [])

  useEffect(() => {
    if (session && !session.user) {
      document.title = 'DevPartner · Sign in'
      if (location.pathname !== '/') history.replaceState(null, '', '/')
    }
  }, [session])

  function preview() {
    const profile = { name: 'Alex Morgan', provider: 'demo', skills: [] }
    sessionStorage.setItem(demoKey, JSON.stringify(profile))
    setSession({ ...session, user: profile })
  }

  if (!session) return <SessionLoading />
  if (!session.user) return <Login available={session.providers} offline={session.offline}
    preview={import.meta.env.DEV ? preview : null} />

  return <Suspense fallback={<SessionLoading />}>
    <Workspace session={session} setSession={setSession} demoKey={demoKey} brand={<Brand />} />
  </Suspense>
}
