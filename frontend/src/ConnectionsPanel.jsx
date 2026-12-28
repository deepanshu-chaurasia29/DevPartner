import { useEffect, useState } from 'react'
import { Check, ChevronRight, Inbox, MessageCircle, UsersRound, X } from 'lucide-react'
import { loadConnections, loadIncomingConnectionRequests, respondToConnectionRequest } from './api'
import { DeveloperIdentity } from './Avatar'
import ChatPanel from './ChatPanel'
import WorkspaceLink from './WorkspaceLink'

export default function ConnectionsPanel({ csrfToken, connections, setConnections, setRequestCount, view, partnerKey, navigate }) {
  const [requests, setRequests] = useState(null)
  const [loadingError, setLoadingError] = useState('')
  const [decisionError, setDecisionError] = useState('')
  const [notice, setNotice] = useState('')
  const [decidingKey, setDecidingKey] = useState(null)
  const partner = connections?.find(developer => developer.developerKey === partnerKey)

  useEffect(() => {
    if (decidingKey !== null) return

    let pending = null
    let stopped = false

    async function refresh() {
      if (pending) return
      pending = new AbortController()
      try {
        const [incoming, connected] = await Promise.all([
          loadIncomingConnectionRequests(pending.signal),
          loadConnections(pending.signal),
        ])
        if (!stopped) {
          setRequests(incoming)
          setRequestCount(incoming.length)
          setConnections(connected)
          setLoadingError('')
        }
      } catch (error) {
        pending.abort()
        if (!stopped) setLoadingError(error.message)
      } finally {
        pending = null
      }
    }

    refresh()
    const refreshTimer = setInterval(refresh, 15_000)
    window.addEventListener('focus', refresh)
    return () => {
      stopped = true
      clearInterval(refreshTimer)
      window.removeEventListener('focus', refresh)
      pending?.abort()
    }
  }, [decidingKey, setConnections, setRequestCount])

  async function respond(senderKey, decision) {
    setDecidingKey(senderKey)
    setDecisionError('')
    setNotice('')
    try {
      await respondToConnectionRequest(senderKey, decision, csrfToken)
      setRequests(current => current.filter(request => request.senderKey !== senderKey))
      setRequestCount(count => Math.max(0, count - 1))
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
      </div>
      <div className="workspace-card result-card" aria-live="polite">
        {loadingError && <p className="warning">{loadingError}</p>}
        {decisionError && <p className="warning">{decisionError}</p>}
        {notice && <p className="no-matches">{notice}</p>}
        {!loadingError && !requests?.length && <div className="workspace-empty">
          <div className="empty-icon"><Inbox size={24} aria-hidden="true" /></div>
          <p>{requests === null ? 'Loading requests…' : 'No incoming requests.'}</p>
        </div>}
        {!!requests?.length && (
          <ul className="match-list" aria-label="Incoming connection requests">
            {requests.map(({ senderKey, username, name }) => {
              const label = username ? '@' + username : name
              return (
                <li key={senderKey} aria-busy={decidingKey === senderKey}>
                  <DeveloperIdentity name={name} username={username} />
                  <div className="connection-actions">
                    <button type="button" className="secondary connect-button" disabled={decidingKey !== null}
                      aria-label={'Reject request from ' + label} onClick={() => respond(senderKey, 'reject')}>
                      <X size={16} aria-hidden="true" />Reject
                    </button>
                    <button type="button" className="primary connect-button" disabled={decidingKey !== null}
                      aria-label={'Accept request from ' + label} onClick={() => respond(senderKey, 'accept')}>
                      <Check size={16} aria-hidden="true" />Accept
                    </button>
                  </div>
                </li>
              )
            })}
          </ul>
        )}
      </div>
    </section>
  )

  if (view !== 'connections') return null

  return (
    <section aria-labelledby="connections-title">
      <div className="page-heading">
        <h1 id="connections-title">Connections</h1>
      </div>
      {loadingError && <p className="warning" role="alert">{loadingError}</p>}
      {!loadingError && !connections?.length && (
        <div className="workspace-card workspace-empty">
          <div className="empty-icon"><UsersRound size={24} aria-hidden="true" /></div>
          <p>{connections === null ? 'Loading connections…' : 'No connections yet.'}</p>
          {connections?.length === 0 && <WorkspaceLink to="/discover" navigate={navigate}>Discover developers</WorkspaceLink>}
        </div>
      )}
      {!!connections?.length && <div className="connection-layout" data-chat-open={Boolean(partner)}>
        <nav className="workspace-card connection-directory" aria-label="Your connections">
          <h2>People <span>{connections.length}</span></h2>
          <ul className="connection-list">
            {connections.map(({ developerKey, username, name }) => (
              <li key={developerKey}>
                <WorkspaceLink to={'/connections/' + developerKey} navigate={navigate}
                  aria-current={partnerKey === developerKey ? 'page' : undefined}
                  aria-label={'Chat with ' + (username ? '@' + username : name)}>
                  <DeveloperIdentity name={name} username={username} />
                  <ChevronRight size={16} aria-hidden="true" />
                </WorkspaceLink>
              </li>
            ))}
          </ul>
        </nav>
        {partner
          ? <ChatPanel key={partner.developerKey} partner={partner} csrfToken={csrfToken}
              close={() => navigate('/connections', true)} />
          : <div className="workspace-card workspace-empty conversation-placeholder">
              <div className="empty-icon"><MessageCircle size={24} aria-hidden="true" /></div>
              <p>{partnerKey ? 'This connection is unavailable.' : 'Choose a connection to start chatting.'}</p>
            </div>}
      </div>}
    </section>
  )
}
