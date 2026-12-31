import { createContext, useContext, useEffect, useState } from 'react'
import { Client } from '@stomp/stompjs'
import { Bell, X } from 'lucide-react'
import { loadCounts, loadSession } from './api'

const RealtimeContext = createContext(null)

export function useRealtime() {
  return useContext(RealtimeContext)
}

function notificationText({ status, incoming, name }) {
  if (incoming && status === 'PENDING') return name + ' sent you a connection request.'
  if (!incoming && status === 'ACCEPTED') return name + ' accepted your connection request.'
  if (!incoming && status === 'REJECTED') return 'Your connection request to ' + name + ' was closed.'
  return ''
}

// One authenticated STOMP session per tab serves connection updates, voice and the open chat.
export default function RealtimeProvider({ csrfToken, ownerKey, onSessionEnded, children }) {
  const [client, setClient] = useState(null)
  // The provider unmounts on logout. Drafts stay in this signed-in tab only.
  const [drafts] = useState(() => new Map())
  const [networkRevision, setNetworkRevision] = useState(0)
  const [revision, setRevision] = useState(0)
  const [notice, setNotice] = useState(null)

  const [counts, setCounts] = useState({ incoming: 0, connected: null, unread: 0 })
  const [countFailure, setCountFailure] = useState(false)
  useEffect(() => {
    if (!csrfToken) return
    const request = new AbortController()
    const timer = setTimeout(() => {
      loadCounts(request.signal).then(value => {
        if (request.signal.aborted) return
        setCounts(value)
        setCountFailure(false)
      }).catch(() => { if (!request.signal.aborted) setCountFailure(true) })
    }, networkRevision === 0 ? 200 : 65)
    return () => { clearTimeout(timer); request.abort() }
  }, [networkRevision, csrfToken])

  function refreshNetwork() {
    setNetworkRevision(value => value + 1)
    setRevision(value => value + 1)
  }

  function clearInvitation(developerKey) {
    setNotice(current => current?.invitation === developerKey ? null : current)
  }

  useEffect(() => {
    if (!notice) return
    const timer = setTimeout(() => setNotice(null), 6000)
    return () => clearTimeout(timer)
  }, [notice])

  useEffect(() => {
    if (!csrfToken) return
    const url = new URL('/ws/chat', window.location.href)
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
    let stopped = false
    let reconnecting = false

    function endSession() {
      if (stopped) return
      stopped = true
      void stomp.deactivate()
      onSessionEnded()
    }

    const stomp = new Client({
      brokerURL: url.href,
      connectHeaders: { 'X-CSRF-TOKEN': csrfToken },
      reconnectDelay: 2500,
      connectionTimeout: 8000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      beforeConnect: async () => {
        if (!reconnecting) return
        // Logout or expiry may have happened while this tab was disconnected.
        try {
          const session = await loadSession()
          if (!session.user || session.user.developerKey !== ownerKey || !session.csrfToken) endSession()
        } catch {
          // The WebSocket handshake still requires a valid session if HTTP is temporarily down.
        }
      },
      onConnect: () => {
        if (stopped) return
        stomp.subscribe('/user/queue/connections', frame => {
          if (stopped) return
          const update = JSON.parse(frame.body)
          setNetworkRevision(value => value + 1)
          if (update.status === 'UNREAD_CHANGED') return
          if (update.status === 'DISCONNECTED') drafts.delete(update.developerKey)
          // A profile edit is a quiet refresh, independent of invitation notifications.
          if (update.status === 'PROFILE_CHANGED') {
            setRevision(value => value + 1)
            return
          }
          const text = notificationText(update)
          if (text) setNotice({ text, invitation: update.incoming ? update.developerKey : null })
          else if (update.status !== 'PENDING') clearInvitation(update.developerKey)
          setRevision(value => value + 1)
        })
        // Read the lists again after the server has registered our subscription.
        const ready = stomp.subscribe('/app/connections.ready', () => {
          if (stopped) return
          ready.unsubscribe()
          setClient(stomp)
          setNetworkRevision(value => value + 1)
          setRevision(value => value + 1)
        })
      },
      onStompError: endSession,
      onWebSocketClose: event => {
        if (stopped) return
        setClient(null)
        if (event.code === 1008) endSession()
        else reconnecting = true
      },
    })
    stomp.activate()
    return () => {
      stopped = true
      void stomp.deactivate()
    }
  }, [csrfToken, ownerKey, onSessionEnded])

  return <RealtimeContext.Provider value={{ client, revision, networkRevision, counts, countFailure, drafts, refreshNetwork, clearInvitation, notice, dismiss: () => setNotice(null) }}>
    {children}
  </RealtimeContext.Provider>
}

export function ConnectionNotice() {
  const { notice, dismiss } = useRealtime()
  return notice && <div className="connection-notice">
    <Bell size={19} aria-hidden="true" />
    <p role="status">{notice.text}</p>
    <button type="button" aria-label="Dismiss connection notification" onClick={dismiss}>
      <X size={17} aria-hidden="true" />
    </button>
  </div>
}
