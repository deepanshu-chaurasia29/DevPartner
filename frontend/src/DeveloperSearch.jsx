import { useState } from 'react'
import { Search, UserPlus } from 'lucide-react'
import { DeveloperIdentity } from './Avatar'
import { searchMatches, sendConnectionRequest } from './api'

const connectionLabels = {
  REQUEST_SENT: 'Request sent',
  CLOSED: 'Request closed',
}

export default function DeveloperSearch({ csrfToken, connections }) {
  const [matches, setMatches] = useState(null)
  const [searching, setSearching] = useState(false)
  const [sendingKey, setSendingKey] = useState(null)
  const [error, setError] = useState('')
  const connectedKeys = new Set(connections?.map(developer => developer.developerKey))
  const visibleMatches = matches?.filter(match => !connectedKeys.has(match.developerKey))

  async function search() {
    setSearching(true)
    setMatches(null)
    setError('')
    try {
      setMatches(await searchMatches())
    } catch (error) {
      setError(error.message || 'Could not search for developers. Please try again.')
    } finally {
      setSearching(false)
    }
  }

  async function connect(developerKey) {
    setSendingKey(developerKey)
    setError('')
    try {
      await sendConnectionRequest(developerKey, csrfToken)
      setMatches(current => current.map(match =>
        match.developerKey === developerKey ? { ...match, connectionState: 'REQUEST_SENT' } : match))
    } catch (error) {
      setError(error.message || 'Could not send the connection request. Please try again.')
    } finally {
      setSendingKey(null)
    }
  }

  return (
    <section aria-labelledby="developer-search-title">
      <div className="page-heading search-heading">
        <div>
          <h1 id="developer-search-title">Discover developers</h1>
          <p>Meet new developers who share at least five of your skills.</p>
        </div>
        <button type="button" className="primary workspace-search" disabled={searching || sendingKey !== null} onClick={search}
          aria-controls="developer-search-results">
          <Search size={17} aria-hidden="true" />{searching ? 'Searching…' : 'Search'}
        </button>
      </div>
      <div id="developer-search-results" className="workspace-card result-card" aria-live="polite" aria-busy={searching}>
        {error && <p className="warning">{error}</p>}
        {!visibleMatches?.length && !error && (
          <div className="workspace-empty">
            <div className="empty-icon"><Search size={24} aria-hidden="true" /></div>
            <p>{searching ? 'Checking your skills…' : visibleMatches ? 'No new matches yet.' : 'Search to find your skill matches.'}</p>
          </div>
        )}
        {!!visibleMatches?.length && (
          <ul className="match-list" aria-label="Matched developers">
            {visibleMatches.map(({ developerKey, username, name, sharedSkillCount, connectionState }) => {
              const label = username ? '@' + username : name
              const status = connectionLabels[connectionState]
              return (
                <li key={developerKey}>
                  <DeveloperIdentity name={name} username={username} />
                  <div className="result-actions">
                    <span className="skill-match">{sharedSkillCount} shared skills</span>
                    {status ? <span className="request-sent">{status}</span> : (
                      <button type="button" className="secondary connect-button" disabled={sendingKey !== null}
                        aria-label={'Connect with ' + label} onClick={() => connect(developerKey)}>
                        <UserPlus size={16} aria-hidden="true" />{sendingKey === developerKey ? 'Sending…' : 'Connect'}
                      </button>
                    )}
                  </div>
                </li>
              )
            })}
          </ul>
        )}
      </div>
    </section>
  )
}
