import { useState } from 'react'
import { CodeXml, Compass, Inbox, MapPin, Pencil, UserRound, UsersRound } from 'lucide-react'
import ProfileEditor from '../features/profile/ProfileEditor'
import StudentProfile, { Visitor } from '../features/profile/StudentProfile'
import { profileCompletion } from '../features/profile/profile'
import '../styles/profile.css'
import Avatar from '../shared/components/Avatar'
import { useRealtime } from '../shared/api/Realtime'
import ConnectionsPanel from '../features/connections/ConnectionsPanel'
import DeveloperSearch from '../features/discovery/DeveloperSearch'
import { SkillIcon } from '../features/skills/SkillIcon'
import WorkspaceLink from '../shared/components/WorkspaceLink'

const pages = [
  { id: 'profile', name: 'Profile', icon: UserRound },
  { id: 'discover', name: 'Discover', icon: Compass },
  { id: 'requests', name: 'Requests', icon: Inbox },
  { id: 'connections', name: 'Connections', icon: UsersRound },
]

// Show the same routes and pending request count on phones and larger screens.
export function WorkspaceNavigation({ view, navigate }) {
  const { counts: { incoming: requestCount, unread } } = useRealtime()
  return <nav aria-label="Workspace" className="workspace-navigation">
    {pages.map(({ id, name, icon: Icon }) => (
      <WorkspaceLink key={id} className="workspace-link" to={'/' + id} navigate={navigate}
        aria-current={view === id ? 'page' : undefined}>
        <Icon size={19} aria-hidden="true" /><span>{name}</span>
        {id === 'connections' && unread > 0 && <span className="workspace-count"
          aria-label={unread + ' unread messages'}>{unread}</span>}
        {id === 'requests' && requestCount > 0 && <span className="workspace-count"
          aria-label={requestCount + ' pending requests'}>{requestCount}</span>}
      </WorkspaceLink>
    ))}
  </nav>
}

function DemoProfile({ user, navigate, saveDemoProfile }) {
  const [editing, setEditing] = useState(false)
  const completion = profileCompletion(user)
  return <section className="workspace-card profile-card" aria-label="Profile and skills">
    <div className="cover" />
    <div className="profile-detail">
      <div className="profile-row">
        <Avatar user={user} />
        <div className="profile-intro">
          <h1 className="profile-name">{user.name}</h1>
          {user.headline && <p className="profile-headline">{user.headline}</p>}
          <p className="identity">
            {user.username && <span>@{user.username}</span>}
            Local demo profile
            {user.location && <span><MapPin size={15} aria-hidden="true" />{user.location}</span>}
          </p>
        </div>
      </div>
      <section aria-label="Profile completion" className="profile-progress">
        <div className="completion-label">
          <strong>{completion.percent}% complete</strong>
          <progress aria-label="Profile completion" value={completion.percent} max="100" />
        </div>
        <p>{completion.missing.length ? 'To add · ' + completion.missing.join(' · ') : 'All profile details filled in'}</p>
        <button className="secondary workspace-button" aria-haspopup="dialog" onClick={() => setEditing(true)}>
          <Pencil size={15} aria-hidden="true" />Edit profile
        </button>
      </section>
      {(user.bio || user.learningGoal) && <div className="about-details">
        {user.bio && <section><h2>About me</h2><p>{user.bio}</p></section>}
        {user.learningGoal && <section><h2>Learning goal</h2><p>{user.learningGoal}</p></section>}
      </div>}
      {editing && <ProfileEditor user={user} save={saveDemoProfile} close={() => setEditing(false)} />}
      <section className="my-skills" aria-labelledby="skills-title">
        <div className="skills-heading">
          <h2 id="skills-title"><CodeXml size={22} aria-hidden="true" />My skills <span>{user.skills.length}</span></h2>
          <WorkspaceLink className="workspace-button secondary" to="/skills" navigate={navigate}>
            <Pencil size={15} aria-hidden="true" />Edit skills
          </WorkspaceLink>
        </div>
        <ul>{user.skills.map(skill => <li key={skill}><SkillIcon name={skill} />{skill}</li>)}</ul>
      </section>
    </div>
  </section>
}

export default function Dashboard({ user, demo, csrfToken, view, partnerKey, navigate, saveDemoProfile,
  session, visitorKey, saveSection }) {
  const { counts, countFailure, refreshNetwork } = useRealtime()
  if (demo) {
    return <main className="workspace demo-workspace"><DemoProfile user={user} navigate={navigate} saveDemoProfile={saveDemoProfile} /></main>
  }

  return <main className="workspace">
    {countFailure && <p className="warning" role="alert">Could not update counts. <button onClick={refreshNetwork}>Retry</button></p>}
    {view === 'profile' && (visitorKey && visitorKey !== user.developerKey
      ? <Visitor key={visitorKey} id={visitorKey} navigate={navigate} csrf={csrfToken} measure={user.student.fields.measureDiscovery==='yes'} />
      : <StudentProfile user={user} session={session} saveSection={saveSection}
          navigate={navigate} connectionCount={counts.connected} requestCount={counts.incoming} />)}
    <div hidden={view !== 'discover'}>
      <DeveloperSearch csrfToken={csrfToken} active={view==='discover'} ownerKey={user.developerKey} skills={user.skills}
        measure={user.student.fields.measureDiscovery==='yes'} navigate={navigate} />
    </div>
    <ConnectionsPanel key={view} csrfToken={csrfToken} view={view} partnerKey={partnerKey} navigate={navigate} />
  </main>
}
