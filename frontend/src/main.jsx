import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { ArrowRight, CodeXml, LogOut, Pencil } from 'lucide-react'
import { FaGithub } from 'react-icons/fa6'
import { FcGoogle } from 'react-icons/fc'
import '@fontsource-variable/dm-sans'
import { loadSession, updateSkills, signOut } from './api'
import SkillEditor from './SkillEditor'
import { SkillIcon } from './SkillIcon'
import artwork from './assets/community.png'
import './styles.css'

const providers = {
  github: { name: 'GitHub', icon: FaGithub },
  google: { name: 'Google', icon: FcGoogle },
}
const demoKey = 'devpartner.preview'
const loginFailed = new URLSearchParams(location.search).get('signin') === 'failed'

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
          {!offline && loginFailed && <p className="warning" role="alert">Sign-in was cancelled or could not be completed. Please try again.</p>}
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

function Avatar({ user }) {
  const [broken, setBroken] = useState(false)
  const initials = user.name.trim().split(/\s+/).slice(0, 2).map(word => word[0]).join('')
  return <div className="avatar" aria-hidden="true">
    {user.avatar && !broken
      ? <img src={user.avatar} referrerPolicy="no-referrer" alt="" onError={() => setBroken(true)} />
      : initials.toUpperCase()}
  </div>
}

function Dashboard({ user, edit }) {
  const provider = providers[user.provider]
  const Icon = provider?.icon
  return (
    <main className="profile panel">
      <div className="cover" />
      <div className="profile-detail">
        <div className="profile-row">
          <Avatar user={user} />
          <button className="secondary" onClick={edit}><Pencil size={16} />Edit skills</button>
        </div>
        <h1>{user.name}</h1>
        <p className="identity">
          {user.username && <span>@{user.username}</span>}
          {provider && <span><Icon size={16} />{provider.name}</span>}
          {!provider && 'Local demo profile'}
        </p>
        <section className="my-skills">
          <h2><CodeXml size={23} /> My skills <span>{user.skills.length}</span></h2>
          <ul>{user.skills.map(skill => <li key={skill}><SkillIcon name={skill} />{skill}</li>)}</ul>
        </section>
      </div>
    </main>
  )
}

function App() {
  const [session, setSession] = useState(null)
  const [editing, setEditing] = useState(false)
  const [message, setMessage] = useState('')
  const user = session?.user
  const showEditor = user && (editing || !user.skills.length)
  const demo = user?.provider === 'demo'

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
    const screen = !user ? 'Sign in' : showEditor ? 'Your skills' : 'My profile'
    document.title = 'DevPartner · ' + screen
    history.replaceState(null, '', !user ? '/' : showEditor ? '/skills' : '/profile')
    window.scrollTo(0, 0)
  }, [session, showEditor, user])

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
    setEditing(false)
    setSession({ ...session, user: saved })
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

  return <>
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
      <SkillEditor user={user} save={save} cancel={() => setEditing(false)} avatar={<Avatar user={user} />} /> :
      <Dashboard user={user} edit={() => setEditing(true)} />}
  </>
}

createRoot(document.getElementById('root')).render(<App />)
