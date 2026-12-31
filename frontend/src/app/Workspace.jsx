import { useCallback, useEffect, useRef, useState } from 'react'
import { LogOut } from 'lucide-react'
import { updateSkills, signOut, saveStudent, changeFile } from '../shared/api/api'
import SkillEditor from '../features/skills/SkillEditor'
import Avatar from '../shared/components/Avatar'
import Dashboard, { WorkspaceNavigation } from './Dashboard'
import WorkspaceLink from '../shared/components/WorkspaceLink'
import RealtimeProvider, { ConnectionNotice } from '../shared/api/Realtime'
import VoiceCalling from '../features/calls/VoiceCalling'
import '../styles/students.css'

const pageTitles = { profile: 'Profile', discover: 'Discover', requests: 'Requests', connections: 'Connections' }

// Keep navigation, calls and live updates mounted across workspace pages.
export default function Workspace({ session, setSession, demoKey, brand }) {
  const scrollRef = useRef(null)
  const [path, setPath] = useState(() => location.pathname)
  const [message, setMessage] = useState('')
  const { user } = session
  const demo = user.provider === 'demo'
  const onboarding = user.onboarding === 'NEW'
  const showEditor = onboarding || path === '/skills' || (demo && !user.skills.length)
  const visitorKey = /^\/profiles\/([\da-f-]{36})$/i.exec(path)?.[1]
  const partnerKey = /^\/connections\/([\da-f-]{36})$/i.exec(path)?.[1]
  const route = visitorKey ? 'profile' : partnerKey ? 'connections' : path.slice(1)
  const view = !demo && Object.hasOwn(pageTitles, route) ? route : 'profile'

  const navigate = useCallback((next, replace = false) => {
    if (next !== location.pathname) {
      if (replace) history.replaceState(null, '', next)
      else history.pushState(null, '', next)
      scrollRef.current?.scrollTo(0, 0)
    }
    setPath(next)
  }, [])

  useEffect(() => {
    const restorePath = () => setPath(location.pathname)
    window.addEventListener('popstate', restorePath)
    return () => window.removeEventListener('popstate', restorePath)
  }, [])

  useEffect(() => {
    const screen = onboarding ? 'Set up your profile' : showEditor ? 'Your skills' : pageTitles[view]
    document.title = 'DevPartner · ' + screen
    if (showEditor) navigate(onboarding ? '/onboarding' : '/skills', true)
    else if (view !== route) navigate('/profile', true)
  }, [showEditor, onboarding, route, view, navigate])

  async function save(skills) {
    let saved
    if (demo) {
      saved = { ...user, skills }
      sessionStorage.setItem(demoKey, JSON.stringify(saved))
    } else {
      try {
        saved = await updateSkills(skills, user.skills, session.csrfToken)
      } catch (error) {
        if (error.current) {
          setSession(current => current.user === user ? { ...current, user: error.current } : current)
        }
        throw error
      }
    }
    setSession(current => current.user === user ? { ...current, user: saved } : current)
    navigate('/profile', true)
  }

  function saveDemoProfile({ photo, ...fields }) {
    const saved = { ...user, ...fields, avatar: photo ?? user.avatar, revision: fields.revision + 1 }
    sessionStorage.setItem(demoKey, JSON.stringify(saved))
    setSession(current => current.user === user ? { ...current, user: saved } : current)
  }

  async function saveSection(edit) {
    const updated = edit.fileKind
      ? await changeFile(edit.fileKind, edit.file, user.revision, session.csrfToken)
      : await saveStudent({ ...edit, revision: user.revision }, session.csrfToken)
    setSession(current => current.user === user ? { ...current, user: updated } : current)
    if (onboarding) navigate('/profile', true)
    return updated
  }

  const endSession = useCallback(() => {
    sessionStorage.removeItem(demoKey)
    sessionStorage.removeItem('discover:' + user.developerKey)
    setSession(current => ({ ...current, user: null, csrfToken: null }))
  }, [demoKey, setSession, user.developerKey])

  async function logout() {
    try {
      if (!demo) await signOut(session.csrfToken)
      endSession()
    } catch {
      setMessage('Could not sign out. Check your connection and try again.')
    }
  }

  return <RealtimeProvider ownerKey={user.developerKey} csrfToken={demo ? null : session.csrfToken} onSessionEnded={endSession}>
    <VoiceCalling scrollRef={scrollRef}>
      <header className="app-header">
        <div className="nav">
          {showEditor ? brand : <WorkspaceLink className="home-link" to="/profile" navigate={navigate}>{brand}</WorkspaceLink>}
          {!showEditor && !demo && <WorkspaceNavigation view={view} navigate={navigate} />}
          <div className="account">
            {!showEditor && !demo && <WorkspaceLink className="account-photo" to="/profile" navigate={navigate}>
              <Avatar user={user} /><span className="visually-hidden">Profile for {user.name}</span>
            </WorkspaceLink>}
            {demo && <span className="demo">Demo</span>}
            <button onClick={logout} className="logout"><LogOut size={17} />{demo ? 'Exit demo' : 'Sign out'}</button>
          </div>
        </div>
        {message && <p role="alert" className="warning">{message}</p>}
      </header>
      <ConnectionNotice />
      {showEditor ?
        <SkillEditor user={user} save={save} onboard={onboarding ? saveSection : null}
          cancel={() => navigate('/profile', true)} avatar={<Avatar user={user} />} /> :
        <Dashboard user={user} demo={demo} csrfToken={session.csrfToken} saveDemoProfile={saveDemoProfile}
          visitorKey={visitorKey} session={session} saveSection={saveSection}
          view={view} partnerKey={partnerKey} navigate={navigate} />}
    </VoiceCalling>
  </RealtimeProvider>
}
