import { useState } from 'react'
import { CodeXml, Compass, Inbox, Pencil, UserRound, UsersRound } from 'lucide-react'
import Avatar from './Avatar'
import ConnectionsPanel from './ConnectionsPanel'
import DeveloperSearch from './DeveloperSearch'
import { SkillIcon } from './SkillIcon'
import WorkspaceLink from './WorkspaceLink'

const pages = [
  { id: 'profile', name: 'Profile', icon: UserRound },
  { id: 'discover', name: 'Discover', icon: Compass },
  { id: 'requests', name: 'Requests', icon: Inbox },
  { id: 'connections', name: 'Connections', icon: UsersRound },
]

function Profile({ user, provider, navigate }) {
  const Icon = provider?.icon
  return <>
    <div className="page-heading"><h1>Profile</h1></div>
    <section className="workspace-card profile-card" aria-label="Profile and skills">
      <div className="cover" />
      <div className="profile-detail">
        <div className="profile-row"><Avatar user={user} /></div>
        <h2 className="profile-name">{user.name}</h2>
        <p className="identity">
          {user.username && <span>@{user.username}</span>}
          {provider ? <span><Icon size={16} aria-hidden="true" />{provider.name}</span> : 'Local demo profile'}
        </p>
        <section className="my-skills" aria-labelledby="skills-title">
          <div className="skills-heading">
            <h2 id="skills-title"><CodeXml size={21} aria-hidden="true" />My skills <span>{user.skills.length}</span></h2>
            <WorkspaceLink className="workspace-button secondary" to="/skills" navigate={navigate}>
              <Pencil size={15} aria-hidden="true" />Edit skills
            </WorkspaceLink>
          </div>
          <ul>{user.skills.map(skill => <li key={skill}><SkillIcon name={skill} />{skill}</li>)}</ul>
        </section>
      </div>
    </section>
  </>
}

export default function Dashboard({ user, provider, csrfToken, view, partnerKey, navigate }) {
  const [connections, setConnections] = useState(null)
  const [requestCount, setRequestCount] = useState(0)
  if (!provider) {
    return <main className="workspace demo-workspace"><Profile user={user} navigate={navigate} /></main>
  }

  return <div className="workspace">
    <aside className="workspace-sidebar">
      <div className="workspace-account">
        <Avatar user={user} />
        <div><strong>{user.name}</strong><span>{user.username ? '@' + user.username : provider.name}</span></div>
      </div>
      <nav aria-label="Workspace" className="workspace-navigation">
        {pages.map(({ id, name, icon: Icon }) => (
          <WorkspaceLink key={id} className="workspace-link" to={'/' + id} navigate={navigate}
            aria-current={view === id ? 'page' : undefined}>
            <Icon size={19} aria-hidden="true" /><span>{name}</span>
            {id === 'requests' && requestCount > 0 && <span className="workspace-count"
              aria-label={requestCount + ' pending requests'}>{requestCount}</span>}
          </WorkspaceLink>
        ))}
      </nav>
    </aside>
    <main className="workspace-main">
      {view === 'profile' && <Profile user={user} provider={provider} navigate={navigate} />}
      <div hidden={view !== 'discover'}>
        <DeveloperSearch csrfToken={csrfToken} connections={connections} />
      </div>
      <ConnectionsPanel csrfToken={csrfToken} connections={connections} setConnections={setConnections}
        setRequestCount={setRequestCount} view={view} partnerKey={partnerKey} navigate={navigate} />
    </main>
  </div>
}
