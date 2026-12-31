import { useState } from 'react'
import { Ban, Bookmark, ChevronDown, EyeOff, ThumbsDown, ThumbsUp, UserPlus } from 'lucide-react'
import { DeveloperIdentity } from '../../shared/components/Avatar'
import { SkillIcon } from '../skills/SkillIcon'
import { confidenceLabels } from './SkillMatch'
import WorkspaceLink from '../../shared/components/WorkspaceLink'
import IntroductionButton from '../connections/IntroductionButton'

const criteria = { skills: 'Skills', collaboration: 'Collaboration goals' }
const labels = { REQUEST_SENT: 'Request sent', CLOSED: 'Request closed' }

const percent = new Intl.NumberFormat('en', { maximumFractionDigits: 1 })
const previewSize = 6

// Use the two profiles' saved skills. A search can match a skill only the other person knows.
function SharedSkills({ person }) {
  const [expanded, setExpanded] = useState(false)
  const { sharedSkills = [], sharedSkillCount: count } = person
  const remaining = sharedSkills.length - previewSize
  return <div className="rec-common">
    <div className="rec-count">
      {count ? count + (count === 1 ? ' shared skill' : ' shared skills') : 'No shared skills'}
      {count > 0 && count < 3 && <span>Low confidence</span>}
    </div>
    {sharedSkills.length > 0 && <div className="rec-skills" role="group" aria-label="Shared skills">
      {(expanded ? sharedSkills : sharedSkills.slice(0, previewSize)).map(skill =>
        <span key={skill}><SkillIcon name={skill} />{skill}</span>)}
      {remaining > 0 && <button type="button" aria-expanded={expanded} onClick={() => setExpanded(!expanded)}>
        {expanded ? 'Show less' : '+' + remaining + ' more'}
      </button>}
    </div>}
  </div>
}

// Keep the evidence available without repeating every detail on the card.
function MatchExplanation({ person, searching }) {
  const { compatibility: fit, sharedSkillCount, matchPercentage } = person
  const showScore = sharedSkillCount >= 3 && fit.score != null
  return <details className="rec-why">
    <summary>
      <span>Why this match? <ChevronDown size={16} aria-hidden="true" /></span>
      {showScore && <span className="compat-score">{percent.format(fit.score)}% {searching ? 'search match' : 'compatibility'}</span>}
    </summary>
    {fit.reasons.map(reason => <p key={reason}>{reason}</p>)}
    {person.connectionState === 'VIEW' && !person.introduction && <p>To connect, they need to share at least 60% of your saved skills.</p>}
    {showScore && <>
      <p>{percent.format(matchPercentage)}% skill similarity · {confidenceLabels[person.confidence]} confidence</p>
      <dl>{Object.entries(criteria).map(([key, label]) => <div key={key}>
        <dt>{label}</dt>
        <dd>{percent.format(fit.criteria[key] * fit.weights[key])} of {percent.format(fit.weights[key])} pts</dd>
        <dd className="match-meter" aria-hidden="true" style={{'--earned': fit.criteria[key] * 100 + '%'}} />
      </div>)}</dl>
    </>}
  </details>
}

// Keep the permitted actions visible, with the same names for tooltips and screen readers.
function CardFeedback({ person, action, busy }) {
  const { saved, relevant, connectionState } = person
  const [dismissed, setDismissed] = useState(null)
  const [review, setReview] = useState('')
  const explanations = {
    PASS:'Remove this suggestion. You can restore it in Hidden.',
    HIDE:'Hide this profile from your results only.',
    BLOCK:'Hide both profiles from each other and prevent new requests.'
  }
  const options = [
    { label: saved ? 'Unsave' : 'Save', icon: Bookmark, kind: 'SAVE', undo: 'UNSAVE', pressed: saved },
    { label: 'Relevant', icon: ThumbsUp, kind: 'RELEVANT', undo: 'RESET', pressed: relevant },
    { label: 'Not interested', icon: ThumbsDown, kind: 'PASS' },
    { label: 'Hide profile', icon: EyeOff, kind: 'HIDE' },
  ]
  if (['AVAILABLE', 'VIEW', 'CLOSED'].includes(connectionState)) {
    options.push({ label: 'Block discovery', icon: Ban, kind: 'BLOCK' })
  }

  return <><div className="rec-feedback" role="group" aria-label={'Feedback for ' + person.name}>
    {options.map(({ label, icon: Icon, kind, undo, pressed }) => (
      <button key={kind} type="button" className={kind === 'BLOCK' ? 'rec-block' : undefined}
        aria-label={label} aria-pressed={pressed} aria-disabled={busy} onClick={event => {
          if (busy) return
          if (explanations[kind] && (event.nativeEvent.pointerType === 'touch' || window.matchMedia('(hover:none)').matches)) {
            setReview(kind)
            return
          }
          setReview('')
          action(person, pressed ? undo : kind)
        }}
        onKeyDown={event => { if (event.key === 'Escape') setDismissed(kind) }}
        onBlur={() => setDismissed(null)} onPointerLeave={() => setDismissed(null)}>
        <Icon size={20} aria-hidden="true" />
        {dismissed !== kind && <span aria-hidden="true">{label}</span>}
      </button>
    ))}
  </div>
  {review && <div className="intro-review">
    <p>{explanations[review]}</p>
    <button type="button" className="secondary connect-button" disabled={busy}
      onClick={() => { setReview(''); action(person,review) }}>{options.find(item=>item.kind===review)?.label}</button>
    <button type="button" className="secondary connect-button" onClick={() => setReview('')}>Cancel</button>
  </div>}</>
}

export default function RecommendationCard({ person, tab, navigate, action, busy }) {
  const { developerKey: id, name, username, avatar, headline, connectionState: state } = person
  const profile = '/profiles/' + id
  const label = username ? '@' + username : name
  const identity = <DeveloperIdentity name={name} username={username} avatar={avatar} />
  if (tab === 'HIDDEN') return <li className="workspace-card muted-card">
    {identity}<button type="button" className="secondary workspace-button" disabled={busy} onClick={() => action(person, 'RESTORE')}>Restore</button>
  </li>

  return <li data-peer={id} className="workspace-card recommendation">
    <div className="rec-heading">
      <WorkspaceLink className="visitor-link" to={profile} navigate={navigate}>{identity}</WorkspaceLink>
      <div className="rec-actions">
        {state === 'AVAILABLE' && <button className="primary connect-button" aria-label={'Connect with ' + label}
          onClick={() => action(person, 'CONNECT')} disabled={busy}><UserPlus size={16} />Connect</button>}
        {state === 'INCOMING' && <WorkspaceLink to="/requests" className="primary workspace-button" navigate={navigate}>Review request</WorkspaceLink>}
        {state === 'CONNECTED' && <WorkspaceLink to={'/connections/' + id} className="primary workspace-button" navigate={navigate}>Chat</WorkspaceLink>}
        {labels[state] && <span className="request-sent">{labels[state]}</span>}
        {state === 'VIEW' && person.introduction && <IntroductionButton offer={person.introduction}
          busy={busy} send={() => action(person, 'INTRODUCE')} />}
        {state === 'VIEW' && !person.introduction && <WorkspaceLink to={profile} navigate={navigate} className="secondary workspace-button">View profile</WorkspaceLink>}
      </div>
    </div>
    {headline && <p className="rec-headline">{headline}</p>}
    {person.openTo?.filter(goal => ['Offering mentorship','Seeking mentorship'].includes(goal)).map(goal =>
      <span className="rec-note" key={goal}>{goal}</span>)}
    <SharedSkills person={person} />
    <MatchExplanation person={person} searching={tab === 'SEARCH'} />
    <CardFeedback person={person} action={action} busy={busy} />
  </li>
}
