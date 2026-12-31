import { useEffect, useState } from 'react'
import { ArrowLeft, ArrowRight, BookOpen, BriefcaseBusiness, Camera, Check, CodeXml, ExternalLink, FileText, FolderGit2,
  Globe, GraduationCap, Handshake, Inbox, LayoutGrid, Link2, UsersRound, MapPin, MessageCircle, Pencil, Plus, Settings, X } from 'lucide-react'
import { FaGithub, FaLinkedin } from 'react-icons/fa6'
import { SiCodechef, SiCodeforces, SiGeeksforgeeks, SiHackerearth, SiHackerrank, SiKaggle, SiLeetcode, SiUnstop } from 'react-icons/si'
import Avatar from '../../shared/components/Avatar'
import { SkillIcon, levelKey } from '../skills/SkillIcon'
import SkillMatch from '../discovery/SkillMatch'
import { VoiceCallButton } from '../calls/VoiceCalling'
import WorkspaceLink from '../../shared/components/WorkspaceLink'
import ProfileEditor from './ProfileEditor'
import StudentModal from './StudentModal'
import AccountSettings from './AccountSettings'
import { labelFor } from './StudentFields'
import RelationshipActions from '../connections/RelationshipActions'
import IntroductionButton from '../connections/IntroductionButton'
import { academics, focus, completion } from './student'
import { getVisitor, sendConnectionRequest, sendFeedback, getWorked } from '../../shared/api/api'
import { useRealtime } from '../../shared/api/Realtime'

const logos = { LinkedIn:FaLinkedin, GitHub:FaGithub, LeetCode:SiLeetcode, Codeforces:SiCodeforces,
  CodeChef:SiCodechef, GeeksforGeeks:SiGeeksforgeeks, HackerRank:SiHackerrank, HackerEarth:SiHackerearth,
  Kaggle:SiKaggle, Unstop:SiUnstop, Portfolio:Globe }
const linkOutcomes = {
  success:'Login connected. Both accounts now open this profile.',
  removed:'Login disconnected.',
  mismatch:'The first verification used a different account. Verify the account you signed in with.',
  conflict:'This sign-in already belongs to a DevPartner account. No accounts were merged.',
  failed:'Verification did not finish. Your sign-in methods are unchanged.',
}

function Section({ title, icon:Icon, action, add, children }) {
  return <section className="workspace-card student-section">
    <div className="section-title"><h2><Icon size={21} aria-hidden="true" />{title}</h2>
      {action && <button className="section-edit" aria-label={(add ? 'Add ' : 'Edit ') + title} onClick={action}>
        {add ? <Plus size={17} /> : <Pencil size={15} />}{add ? 'Add' : 'Edit'}</button>}
    </div>
    {children}
  </section>
}

function External({ href, children }) {
  return <a className="external" href={href} target="_blank" rel="noopener noreferrer">{children}<ExternalLink size={14} aria-hidden="true" /></a>
}

function FieldList({ fields, names }) {
  return <dl className="student-facts">{names.filter(key => fields[key]).map(key =>
    <div key={key}><dt>{labelFor(key)}</dt><dd>{fields[key]}</dd></div>)}</dl>
}

function RecordList({ items, project, edit }) {
  return items.map((entry,index) => <article key={index} className="record">
    <div className="record-heading"><span>{project ? entry.status : entry.type}</span>
      {edit && <button className="section-edit" onClick={() => edit(project ? 'projects' : 'experience', index)}
        aria-label={'Edit ' + (entry.name || entry.title)}><Pencil size={15} />Edit</button>}</div>
    <h3>{entry.name || entry.title}</h3>
    {(entry.organization || entry.date) && <p>{[entry.organization,entry.date].filter(Boolean).join(' · ')}</p>}
    {entry.description && <p>{entry.description}</p>}
    {entry.technologies && <p><strong>Built with </strong>{entry.technologies}</p>}
    {entry.contribution && <p><strong>My contribution </strong>{entry.contribution}</p>}
    <div className="record-links">
      {entry.repository && <External href={entry.repository}><FaGithub/>Repository</External>}
      {entry.demo && <External href={entry.demo}>Live demo</External>}
      {entry.url && <External href={entry.url}>View details</External>}
    </div>
  </article>)
}

function Progress({ user, go }) {
  const { percent, missing } = completion(user)
  return <section className="workspace-card student-section student-progress" aria-label="Profile completion">
    <div className="progress-ring" style={{'--completion': percent + '%'}} role="progressbar"
      aria-label="Profile completion" aria-valuenow={percent} aria-valuemin={0} aria-valuemax={100}>
      <strong>{percent}%</strong>
    </div>
    <h2>Profile completion</h2>
    {missing.length ? <>
      <button className="progress-step" onClick={() => go(missing[0][0])}>{missing[0][1]}<ArrowRight size={16}/></button>
      {missing.length > 1 && <details><summary>{missing.length - 1} more {missing.length === 2 ? 'suggestion' : 'suggestions'}</summary>
        {missing.slice(1).map(([key,label]) => <button key={label} className="progress-step" onClick={() => go(key)}>{label}<ArrowRight size={15}/></button>)}
      </details>}
    </> : <p className="section-note">Your profile is complete.</p>}
  </section>
}

function VisitorActions({ user, navigate, csrf }) {
  const [worked,setWorked] = useState(null)
  useEffect(()=>{
    if(user.relationship!=='connected') return
    const controller = new AbortController()
    getWorked(user.developerKey,controller.signal).then(setWorked).catch(()=>{})
    return ()=>controller.abort()
  },[user.relationship,user.developerKey])
  async function collaboration(){
    setError('')
    setSending(true)
    try { await sendFeedback(user.developerKey,worked?'UNDO_WORKED':'WORKED',csrf); setWorked(!worked) }
    catch(error){ setError(error.message) }
    finally { setSending(false) }
  }
  const [sending, setSending] = useState(false)
  const [sent, setSent] = useState(false)
  const [error, setError] = useState('')
  async function connect() {
    setError('')
    setSending(true)
    try { await sendConnectionRequest(user.developerKey, csrf, user.introduction ?? undefined); setSent(true) }
    catch (error) { setError(error.message) }
    finally { setSending(false) }
  }
  const status = user.relationship
  return <div className="student-actions">
    {status === 'connected' ? <>
      <WorkspaceLink className="workspace-button primary" navigate={navigate} to={'/connections/' + user.developerKey}>
        <MessageCircle size={17}/>{user.canMessage ? 'Message' : 'Chat history'}</WorkspaceLink>
      {user.canCall && <VoiceCallButton developer={user} />}
      {worked!==null && <button type="button" onClick={collaboration} disabled={sending} aria-pressed={worked}
        className="secondary workspace-button">{worked?'Collaboration recorded':'Worked together?'}</button>}
    </> : status === 'incoming' ? <WorkspaceLink className="workspace-button primary" navigate={navigate} to="/requests">Review request</WorkspaceLink>
      : status === 'closed' ? <span>Request closed</span>
      : status === 'sent' || sent ? <span>Request sent</span>
      : user.introduction ? <IntroductionButton offer={user.introduction} busy={sending} send={connect} />
      : status === 'unmatched' ? <span className="section-note">Peer invitations need 60% of your saved skills.</span>
      : status === 'available' && <button className="primary workspace-button" disabled={sending} onClick={connect}>{sending ? 'Sending…' : 'Connect'}</button>}
    {['connected','incoming','sent'].includes(status) && <RelationshipActions id={user.developerKey}
      csrf={csrf} state={status} done={() => { setSent(false); navigate('/connections') }} />}
    {error && <p className="warning" role="alert">{error}</p>}
  </div>
}

export function Visitor({ id, navigate, csrf, measure }) {
  const [data, setData] = useState(null)
  const [error, setError] = useState('')
  const [retry, setRetry] = useState(0)
  const { revision } = useRealtime()
  const loaded = Boolean(data)
  useEffect(()=>{
    if(measure && loaded) sendFeedback(id,'VISIT',csrf).catch(()=>{})
  },[measure,loaded,id,csrf])
  useEffect(() => {
    const controller = new AbortController()
    getVisitor(id, controller.signal).then(value => { if (!controller.signal.aborted) { setData(value); setError('') } })
      .catch(error => { if (!controller.signal.aborted) { setData(null); setError(error.message) } })
    return () => controller.abort()
  }, [id,revision,retry])
  const friend = data?.relationship === 'connected'
  return <>
    {friend && <WorkspaceLink className="friends-back" to="/connections" navigate={navigate}>
      <ArrowLeft size={16} aria-hidden="true"/>Back to connections
    </WorkspaceLink>}
    {data ? <StudentProfile user={data} navigate={navigate} csrf={csrf} />
      : <section className="workspace-empty workspace-card" aria-live="polite">
          <h1>{error || 'Loading profile…'}</h1>
          {error && <button type="button" className="secondary workspace-button" onClick={()=>{setError('');setRetry(n=>n+1)}}>Retry</button>}
          {error && (friend
            ? <WorkspaceLink to={'/connections/' + id} navigate={navigate}>Open chat</WorkspaceLink>
            : <WorkspaceLink to="/discover" navigate={navigate}>Discover developers</WorkspaceLink>)}
        </section>}
  </>
}

// Render the same sections for owner and visitor. Visitors receive an already filtered response.
export default function StudentProfile({ user, session, saveSection, connectionCount, requestCount, navigate, csrf }) {
  const owner = Boolean(session)
  const { fields, links, projects, experience, openTo } = user.student
  const result = owner && new URLSearchParams(location.search).get('link')
  const [selectedTab, setTab] = useState(result ? 'Settings' : 'Overview')
  const [notice, setNotice] = useState(() => result && Object.hasOwn(linkOutcomes, result) ? linkOutcomes[result] : '')
  const [editor, setEditor] = useState(null)
  const edit = owner ? (kind, index) => setEditor({ kind, index }) : null
  const action = kind => owner ? () => edit(kind) : null
  const hasWork = projects.length || experience.length || user.resume
  const go = kind => {
    if (kind === 'skills') navigate('/skills')
    else if (kind === 'portfolio') setTab('Portfolio')
    else edit(kind)
  }
  useEffect(() => {
    if (result) history.replaceState(null, '', location.pathname)
  }, [result])
  useEffect(() => {
    if (!notice || Object.values(linkOutcomes).includes(notice)) return
    const timer = setTimeout(() => setNotice(''), 4000)
    return () => clearTimeout(timer)
  }, [notice])
  async function save(changes, message = 'Profile saved.') {
    await saveSection(changes)
    setNotice(message)
  }
  const tabs = ['Overview', ...(owner || hasWork ? ['Portfolio'] : []), ...(owner ? ['Settings'] : [])]
  const tab = tabs.includes(selectedTab) ? selectedTab : 'Overview'
  const hasFocus = focus.some(key => fields[key])
  const hasAcademic = academics.some(key => fields[key])
  return <div className="student-page">
    {notice && <div role="status" className="student-notice"><span>{notice}</span>
      <button onClick={() => setNotice('')} aria-label="Dismiss"><X size={17}/></button></div>}
    <section className="workspace-card profile-card student-header" aria-label="Student profile">
      <div className="cover">
        {user.cover && <img src={user.cover} alt="" />}
        {owner && <button className="cover-change" onClick={action('cover')}><Camera size={16} />Edit cover</button>}
      </div>
      <div className="profile-detail">
        <div className="profile-row">
          <Avatar user={user}/>
          <div className="profile-intro">
            <h1 className="profile-name">{user.name}</h1>
            {user.headline && <p className="profile-headline">{user.headline}</p>}
            <p className="identity">
              {user.username && <span>@{user.username}</span>}
              {user.location && <span><MapPin size={14}/>{user.location}</span>}
              {user.online === true ? <span className="presence">Online</span>
                : user.lastSeen ? <span>Last seen {new Date(user.lastSeen).toLocaleString()}</span>
                : user.online === false && <span>Offline</span>}
            </p>
          </div>
          {owner ? <div className="student-actions owner-actions">
            <button className="secondary workspace-button" onClick={action('personal')}><Pencil size={15}/>Edit profile</button>
            <WorkspaceLink to="/discover" className="primary workspace-button" navigate={navigate}>Find teammates <ArrowRight size={15} aria-hidden="true"/></WorkspaceLink>
          </div> : <VisitorActions user={user} navigate={navigate} csrf={csrf} />}
        </div>
        {!owner && <SkillMatch match={user} profile />}
        {owner && <div className="student-counts">
          <WorkspaceLink to="/connections" navigate={navigate}><UsersRound size={16} aria-hidden="true"/><strong>{connectionCount ?? '…'}</strong> {connectionCount === 1 ? 'Connection' : 'Connections'}</WorkspaceLink>
          <WorkspaceLink to="/requests" navigate={navigate}><Inbox size={16} aria-hidden="true"/><strong>{requestCount}</strong> {requestCount === 1 ? 'Request' : 'Requests'}</WorkspaceLink>
          {user.privacy.visibility !== 'members' && <button className="visibility-note" onClick={() => edit('privacy')}>
            <Settings size={15}/>{user.privacy.visibility === 'private' ? 'Only you can see this profile' : 'Visible to connections only'}
          </button>}
        </div>}
        {tabs.length > 1 && <nav className="student-tabs" aria-label="Profile sections">
          {tabs.map(name => <button key={name} aria-pressed={tab === name} onClick={() => { setTab(name); setNotice('') }}>
            {name === 'Overview' && <LayoutGrid size={16} aria-hidden="true"/>}
            {name === 'Portfolio' && <FolderGit2 size={16} aria-hidden="true"/>}
            {name === 'Settings' && <Settings size={16} aria-hidden="true"/>}{name}</button>)}
        </nav>}
      </div>
    </section>
    {tab === 'Settings' && owner && <AccountSettings session={session} edit={edit}/>}
    {tab === 'Overview' && <div className="student-grid">
      <div className="student-stack">
        {(owner || user.bio || user.email || fields.languages || user.learningGoal) &&
          <Section icon={BookOpen} title="About me" action={action('personal')}>
            {user.bio ? <p className="section-note">{user.bio}</p> : owner && <p className="section-note">Tell potential partners what you enjoy building.</p>}
            <dl className="student-facts">
              {fields.languages && <div><dt>Languages</dt><dd>{fields.languages}</dd></div>}
              {(fields.contactEmail || user.email) && <div><dt>Email {owner && '· ' + (user.privacy.contact === 'private' ? 'Private' : user.privacy.contact)}</dt><dd>{fields.contactEmail || user.email}</dd></div>}
              {user.learningGoal && <div><dt>Learning goal</dt><dd>{user.learningGoal}</dd></div>}
            </dl>
          </Section>}
        {(owner || user.skills.length > 0 || hasFocus) && <Section icon={CodeXml} title="Skills & interests" action={action('focus')}>
          {user.skills.length > 0 && <ul className="skill-chips">{user.skills.map(skill =>
            <li key={skill}><SkillIcon name={skill}/>{skill}{fields[levelKey(skill)] && ' · '+fields[levelKey(skill)]}</li>)}</ul>}
          {owner && <div className="skill-controls">
            <WorkspaceLink to="/skills" navigate={navigate}>{user.skills.length ? 'Edit technical skills' : 'Add technical skills'}</WorkspaceLink>
            <WorkspaceLink to="/discover" navigate={navigate}>Discover developers <ArrowRight size={14}/></WorkspaceLink>
          </div>}
          <FieldList fields={fields} names={focus}/>
        </Section>}
        {(owner || hasAcademic) && <Section icon={GraduationCap} title="Education" action={action('academic')}>
          {hasAcademic ? <FieldList fields={fields} names={academics}/> : <p className="section-note">Add your college, course and graduation year.</p>}
        </Section>}
      </div>
      <aside className="student-stack">
        {owner && <Progress user={user} go={go} />}
        {(owner || openTo.length > 0) && <Section icon={Handshake} title="Open to" action={action('openTo')}>
          {openTo.length ? <div className="badges">{openTo.map(item => <span key={item}><Check size={13}/>{item}</span>)}</div>
            : <p className="section-note">Choose the opportunities you’re interested in.</p>}
        </Section>}
        {(owner || links.length > 0) && <Section icon={Link2} title="Coding profiles" action={action('links')} add>
          {!links.length && <p className="section-note">Share your work on GitHub, LinkedIn or another platform.</p>}
          {links.map(({platform, url, label},i) => {
            const Icon = logos[platform] || Link2
            return <div className="platform-link" key={i}><External href={url}>
              {platform === 'AtCoder' ? <b>AC</b> : <Icon size={18}/>}{label}</External>
              {owner && <button onClick={() => edit('links',i)} aria-label={'Edit ' + label}><Pencil size={15}/></button>}</div>
          })}
        </Section>}
      </aside>
    </div>}
    {tab === 'Portfolio' && <div className="student-grid">
      <div className="student-stack">
        {(owner || projects.length > 0) && <Section icon={FolderGit2} title="Projects" action={action('projects')} add>
          {projects.length ? <RecordList project items={projects} edit={edit}/> : <p className="section-note">Share what you built, your role and a working demo.</p>}
        </Section>}
        {(owner || experience.length > 0) && <Section icon={BriefcaseBusiness} title="Experience & achievements" action={action('experience')} add>
          {experience.length ? <RecordList items={experience} edit={edit}/> : <p className="section-note">Add internships, jobs, certifications, hackathons, awards, publications and leadership roles.</p>}
        </Section>}
      </div>
      {(owner || user.resume) && <Section icon={FileText} title="Résumé" action={action('resume')} add={!user.resume}>
        {user.resume ? <a className="external" href={'/api/profiles/' + user.developerKey + '/resume'} download>Download résumé (PDF)</a>
          : <p className="section-note">Upload a PDF. You decide who can download it.</p>}
      </Section>}
    </div>}
    {editor?.kind === 'personal' && <ProfileEditor user={user} close={() => setEditor(null)}
      save={(personal, identity) => save({ section:'personal', username:identity.username, personal,
        student:{ ...user.student, fields:{ ...fields, languages:identity.languages, contactEmail:identity.contactEmail } } })} />}
    {editor && editor.kind !== 'personal' && <StudentModal user={user} edit={editor} save={save} close={() => setEditor(null)} />}
  </div>
}
