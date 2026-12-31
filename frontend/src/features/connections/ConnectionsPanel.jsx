import { useEffect, useState } from 'react'
import { ArrowRight, ArrowUpRight, Check, Inbox, MessageCircle, Send, UsersRound, X } from 'lucide-react'
import RelationshipActions from './RelationshipActions'
import { loadDirectory, respondToConnectionRequest } from '../../shared/api/api'
import { DeveloperIdentity } from '../../shared/components/Avatar'
import ChatPanel from '../chat/ChatPanel'
import { useRealtime } from '../../shared/api/Realtime'
import WorkspaceLink from '../../shared/components/WorkspaceLink'

export default function ConnectionsPanel({ csrfToken, view, partnerKey, navigate }) {
  const { networkRevision, clearInvitation, refreshNetwork, counts } = useRealtime()
  const [sent, setSent] = useState(false)
  const [cursors, setCursors] = useState([])
  const [retry, setRetry] = useState(0)
  const [page, setPage] = useState(null)
  const [loadingError, setLoadingError] = useState('')
  const [decisionError, setDecisionError] = useState('')
  const [notice, setNotice] = useState('')
  const [decidingKey, setDecidingKey] = useState(null)
  const section = view === 'connections' ? 'partners' : view === 'requests' ? (sent ? 'sent' : 'incoming') : null
  const cursor = cursors.at(-1)
  const list = page?.section === section && page?.cursor === cursor ? page : null
  const requests = list?.people ?? null
  const connections = list?.people ?? null
  const partner = list?.selected?.developerKey === partnerKey ? list?.selected : null

  useEffect(() => {
    if (!section || decidingKey !== null) return
    const request = new AbortController()
    const timer = setTimeout(async () => {
      try {
        const result = await loadDirectory(section, cursor, partnerKey, request.signal)
        if (request.signal.aborted) return
        if (!result.people.length && cursor) setCursors(current => current.slice(0, -1))
        else setPage({ ...result, section, cursor })
        setLoadingError('')
      } catch (error) {
        if (!request.signal.aborted) {
          setPage(null)
          setLoadingError(error.message)
        }
      }
    }, 60)
    return () => { clearTimeout(timer); request.abort() }
  }, [section, cursor, networkRevision, decidingKey, retry, partnerKey])

  const pagination = (list?.next || cursor) && <div className="search-pages">
    <button className="secondary" disabled={!cursor} onClick={() => setCursors(old => old.slice(0,-1))}>Previous</button>
    <button className="secondary" disabled={!list?.next} onClick={() => setCursors(old => [...old, list.next])}>Next</button>
  </div>

  const loadFailure = loadingError && <p className="warning" role="alert">
    {loadingError} <button type="button" onClick={() => setRetry(value => value + 1)}>Retry</button>
  </p>

  async function respond(senderKey, decision) {
    setDecidingKey(senderKey)
    setDecisionError('')
    setNotice('')
    try {
      await respondToConnectionRequest(senderKey, decision, csrfToken)
      clearInvitation(senderKey)
      refreshNetwork()
      setNotice(decision === 'accept' ? 'Connection accepted.' : 'Request rejected.')
    } catch (error) {
      setDecisionError(error.message)
    } finally {
      setDecidingKey(null)
    }
  }

  if (view === 'requests') return (
    <section aria-labelledby="connection-inbox-title">
      <div className="page-heading">
        <h1 id="connection-inbox-title">Connection requests</h1>
        <p>Accept a request to start chatting or make a voice call.</p>
      </div>
      <div className="workspace-card result-card" aria-live="polite">
        <nav className="discovery-tabs" aria-label="Request lists">
          {['Incoming','Sent'].map((name,i) => <button type="button" key={name} aria-pressed={sent === Boolean(i)}
            onClick={() => { setSent(Boolean(i)); setCursors([]); setNotice(''); setDecisionError('') }}>
              {i ? <Send size={16} aria-hidden="true"/> : <Inbox size={17} aria-hidden="true"/>}{name}
              {!i && counts.incoming > 0 && <span className="request-total" aria-hidden="true">{counts.incoming}</span>}
            </button>)}
        </nav>
        {loadFailure}
        {decisionError && <p className="warning">{decisionError}</p>}
        {notice && <p className="no-matches">{notice}</p>}
        {!loadingError && !requests?.length && <div className="workspace-empty">
          <div className="empty-icon">{sent ? <Send aria-hidden="true" /> : <Inbox aria-hidden="true" />}</div>
          <p>{requests === null ? 'Loading requests…' : sent ? 'No sent requests.' : 'No incoming requests.'}</p>
            {requests?.length === 0 && <WorkspaceLink to="/discover" navigate={navigate}>Discover teammates <ArrowRight size={16} aria-hidden="true"/></WorkspaceLink>}
        </div>}
        {!!requests?.length && (
          <ul className="match-list" aria-label={sent ? 'Sent connection requests' : 'Incoming connection requests'}>
            {requests.map(({ developerKey: senderKey, username, name, avatar, introduction }) => {
              const label = username ? '@' + username : name
              return (
                <li key={senderKey} aria-busy={decidingKey === senderKey}>
                  <WorkspaceLink className="visitor-link" to={'/profiles/' + senderKey} navigate={navigate}>
                    <DeveloperIdentity name={name} username={username} avatar={avatar} />
                  </WorkspaceLink>
                  {introduction && <span className="rec-note">{introduction}</span>}
                  {!sent && <div className="connection-actions">
                    <button type="button" className="secondary connect-button" disabled={decidingKey !== null}
                      aria-label={'Reject request from ' + label} onClick={() => respond(senderKey, 'reject')}>
                      <X size={16} aria-hidden="true" />Reject
                    </button>
                    <button type="button" className="primary connect-button" disabled={decidingKey !== null}
                      aria-label={'Accept request from ' + label} onClick={() => respond(senderKey, 'accept')}>
                      <Check size={16} aria-hidden="true" />Accept
                    </button>
                  </div>}
                  <RelationshipActions id={senderKey} csrf={csrfToken} state={sent ? 'sent' : 'incoming'} />
                </li>
              )
            })}
          </ul>
        )}
        {pagination}
      </div>
    </section>
  )

  if (view !== 'connections') return null

  return (
    <section className="connections-page" aria-labelledby="connections-title">
      <div className="page-heading">
        <h1 id="connections-title">Connections</h1>
      </div>
      {loadFailure}
      {!loadingError && !connections?.length && (
        <div className="workspace-card workspace-empty">
          <div className="empty-icon"><UsersRound size={24} aria-hidden="true" /></div>
          <p>{connections === null ? 'Loading connections…' : 'No connections yet.'}</p>
          {connections?.length === 0 && <WorkspaceLink to="/discover" navigate={navigate}>Discover teammates <ArrowRight size={16} aria-hidden="true"/></WorkspaceLink>}
        </div>
      )}
      {!!connections?.length && <div className="connection-layout" data-chat-open={Boolean(partner)}>
        <nav className="workspace-card connection-directory" aria-label="Your connections">
          <h2>People <span>{counts.connected ?? connections.length}</span></h2>
          <ul className="connection-list">
            {connections.map(({ developerKey, username, name, avatar, unread }) => (
              <li key={developerKey}>
                <WorkspaceLink className="friend-chat" to={'/connections/' + developerKey} navigate={navigate}
                  aria-current={partnerKey === developerKey ? 'page' : undefined}>
                  <span className="visually-hidden">Chat with </span>
                  <DeveloperIdentity name={name} username={username} avatar={avatar} />
                  {unread > 0 ? <span className="unread-count" aria-label={unread + ' unread messages'}>{unread}</span>
                    : <MessageCircle size={18} aria-hidden="true" />}
                </WorkspaceLink>
                <WorkspaceLink className="friend-profile" to={'/profiles/' + developerKey} navigate={navigate}>
                  View profile<span className="visually-hidden"> of {username ? '@' + username : name}</span>
                  <ArrowUpRight size={14} aria-hidden="true" />
                </WorkspaceLink>
              </li>
            ))}
          </ul>
          {pagination}
        </nav>
        {partner
          ? <ChatPanel key={partner.developerKey} partner={partner} navigate={navigate} csrf={csrfToken}
              close={() => navigate('/connections', true)} />
          : <div className="workspace-card workspace-empty conversation-placeholder">
              <div className="empty-icon"><MessageCircle size={24} aria-hidden="true" /></div>
              <p>{partnerKey ? 'This connection is unavailable.' : 'Choose a connection to start chatting.'}</p>
            </div>}
      </div>}
    </section>
  )
}
