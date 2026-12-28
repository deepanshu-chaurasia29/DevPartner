import { useCallback, useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { ArrowRight, LogOut } from 'lucide-react'
import { FaGithub } from 'react-icons/fa6'
import { FcGoogle } from 'react-icons/fc'
import '@fontsource-variable/dm-sans'
import { loadSession, updateSkills, signOut } from './api'
import SkillEditor from './SkillEditor'
import Avatar from './Avatar'
import Dashboard from './Dashboard'
import VoiceCalling from './VoiceCalling'
import artwork from './assets/community.png'
import './styles.css'

const providers = {
  github: { name: 'GitHub', icon: FaGithub },
  google: { name: 'Google', icon: FcGoogle },
}
const demoKey = 'devpartner.preview'
const signInErrors = new Map([
  ['session-expired', 'Your sign-in session expired. Start again with Continue with Google or GitHub.'],
  ['cancelled', 'Sign-in was cancelled. You can try again below.'],
  ['failed', 'Sign-in could not be completed. Please try again.'],
])
const signInError = signInErrors.get(new URLSearchParams(location.search).get('signin'))

function Brand() {
  return <div className="brand"><img width="40" height="40" src="/devpartner.svg" alt="" />DevPartner</div>
}

function Login({ available, preview, offline }) {
  const [setup, setSetup] = useState(null)
  return (
    <main className="center">
      <div className="login-card">
        <img className="artwork" src={artwork} alt="Two developers working together on a laptop" />
        <section className="login-content">
          <Brand />
          <h1>Welcome aboard<span>!</span></h1>
          <p className="subtitle">Sign in to create your developer profile or pick up where you left off.</p>
          {offline && <p className="warning" role="alert">The API is offline. Start the backend and <a href="/">retry</a>.</p>}
          {!offline && signInError && <p className="warning" role="alert">{signInError}</p>}
          <div className="auth-buttons">
            {Object.entries(providers).map(([id, { name, icon: Icon }]) => {
              const contents = <><Icon size={22} aria-hidden="true" />Continue with {name}</>
              return available[id] ?
                <a className={'auth ' + id} key={id} href={'/oauth2/authorization/' + id}>{contents}</a> :
                <button className={'auth ' + id} key={id} disabled={offline} onClick={() => setSetup(id)}>{contents}</button>
            })}
          </div>
          {preview && <>
            <div className="divider">or</div>
            <button className="preview-link" onClick={preview}>Try a demo profile <ArrowRight size={17} /></button>
            <p className="caption">Demo skills stay in this tab only.</p>
          </>}
          {setup && <Setup provider={setup} close={() => setSetup(null)} />}
        </section>
      </div>
    </main>
  )
}

function Setup({ provider, close }) {
  const { name, icon: Icon } = providers[provider]
  return (
    <dialog ref={node => { if (node && !node.open) node.showModal() }} onClose={close} aria-labelledby="setup-title">
      <Icon size={32} />
      <h2 id="setup-title">Set up {name} sign-in</h2>
      <p>This local app needs a {name} client ID and secret. Register the callback below, add the credentials to <code>backend/.env</code>, then restart the API.</p>
      <code className="callback">{location.origin}/login/oauth2/code/{provider}</code>
      <form method="dialog"><button className="primary">Got it</button></form>
    </dialog>
  )
}

const pageTitles = { profile: 'Profile', discover: 'Discover', requests: 'Requests', connections: 'Connections' }

function App() {
  const [session, setSession] = useState(null)
  const [path, setPath] = useState(() => location.pathname)
  const [message, setMessage] = useState('')
  const user = session?.user
  const showEditor = Boolean(user && (path === '/skills' || !user.skills.length))
  const demo = user?.provider === 'demo'
  const partnerKey = /^\/connections\/([\da-f-]{36})$/i.exec(path)?.[1]
  const route = partnerKey ? 'connections' : path.slice(1)
  const view = !demo && Object.hasOwn(pageTitles, route) ? route : 'profile'

  const navigate = useCallback((next, replace = false) => {
    if (next !== location.pathname) {
      if (replace) history.replaceState(null, '', next)
      else history.pushState(null, '', next)
      window.scrollTo(0, 0)
    }
    setPath(next)
  }, [])

  useEffect(() => {
    const restorePath = () => setPath(location.pathname)
    window.addEventListener('popstate', restorePath)
    return () => window.removeEventListener('popstate', restorePath)
  }, [])

  useEffect(() => {
    loadSession().then(data => {
      if (import.meta.env.DEV && !data.user && sessionStorage.getItem(demoKey)) {
        data.user = JSON.parse(sessionStorage.getItem(demoKey))
      }
      setSession(data)
    }).catch(() => setSession({ providers: {}, offline: true }))
  }, [])

  useEffect(() => {
    if (!session) return
    const screen = !user ? 'Sign in' : showEditor ? 'Your skills' : pageTitles[view]
    document.title = 'DevPartner · ' + screen
    if (!user) navigate('/', true)
    else if (showEditor) navigate('/skills', true)
    else if (view !== route) navigate('/profile', true)
  }, [session, showEditor, user, route, view, navigate])

  function preview() {
    const profile = { name: 'Alex Morgan', provider: 'demo', skills: [] }
    sessionStorage.setItem(demoKey, JSON.stringify(profile))
    setSession({ ...session, user: profile })
  }

  async function save(skills) {
    let saved
    if (demo) {
      saved = { ...user, skills }
      sessionStorage.setItem(demoKey, JSON.stringify(saved))
    } else {
      saved = await updateSkills(skills, session.csrfToken)
    }
    setSession({ ...session, user: saved })
    navigate('/profile', true)
  }

  async function logout() {
    try {
      if (!demo) await signOut(session.csrfToken)
      sessionStorage.removeItem(demoKey)
      location.replace('/')
    } catch {
      setMessage('Could not sign out. Check your connection and try again.')
    }
  }

  if (!session) return <main className="center"><Brand /></main>
  if (!user) return <Login available={session.providers} offline={session.offline}
    preview={import.meta.env.DEV ? preview : null} />

  return <VoiceCalling csrfToken={demo ? null : session.csrfToken}>
    <header>
      <div className="nav">
        <Brand />
        <div className="account">
          {demo && <span className="demo">Demo</span>}
          <button onClick={logout} className="logout"><LogOut size={17} />{demo ? 'Exit demo' : 'Sign out'}</button>
        </div>
      </div>
      {message && <p role="alert" className="warning">{message}</p>}
    </header>
    {showEditor ?
      <SkillEditor user={user} save={save} cancel={() => navigate('/profile', true)} avatar={<Avatar user={user} />} /> :
      <Dashboard user={user} provider={providers[user.provider]} csrfToken={session.csrfToken}
        view={view} partnerKey={partnerKey} navigate={navigate} />}
  </VoiceCalling>
}

createRoot(document.getElementById('root')).render(<App />)
