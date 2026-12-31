import { useState } from 'react'
import { changeRelationship } from '../../shared/api/api'
import { useRealtime } from '../../shared/api/Realtime'

const actions = {
  withdraw: ['Withdraw', 'Cancel this outgoing invitation?'],
  disconnect: ['Disconnect', 'End this connection? Chat and calls will stop. History stays saved.'],
  block: ['Block', 'Stop contact and hide both profiles from each other? Unblocking will not restore the connection.'],
}

// Confirm safety changes where the student is already looking at the relationship.
export default function RelationshipActions({ id, csrf, state, done }) {
  const { refreshNetwork } = useRealtime()
  const [review, setReview] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function confirm() {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      await changeRelationship(id, review, csrf)
      setReview('')
      refreshNetwork()
      done?.(review)
    } catch (e) { setError(e.message) }
    finally { setBusy(false) }
  }
  const choices = state === 'sent' ? ['withdraw','block'] : state === 'incoming' ? ['block'] : ['disconnect','block']
  return <div className="relationship-actions">
    {review ? <>
      <span>{actions[review][1]}</span>
      <button type="button" className="danger-link" disabled={busy} onClick={confirm}>Confirm {review}</button>
      <button type="button" disabled={busy} onClick={() => { setReview(''); setError('') }}>Cancel</button>
    </> : choices.map(key => <button type="button" key={key} onClick={() => setReview(key)}>{actions[key][0]}</button>)}
    {error && <p role="alert" className="warning">{error}</p>}
  </div>
}
