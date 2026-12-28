import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Client } from '@stomp/stompjs'
import { Send, X } from 'lucide-react'
import { loadChatHistory } from './api'
import { VoiceCallButton } from './VoiceCalling'

const MAX_LENGTH = 2000
const formatTime = new Intl.DateTimeFormat(undefined, { dateStyle: 'short', timeStyle: 'short' })

function mergeMessages(current, incoming) {
  const byId = new Map([...current, ...incoming].map(message => [message.id, message]))
  return [...byId.values()].sort((a, b) => BigInt(a.id) < BigInt(b.id) ? -1 : 1)
}

export default function ChatPanel({ partner, csrfToken, close }) {
  const { developerKey } = partner
  const label = partner.username ? '@' + partner.username : partner.name
  const [messages, setMessages] = useState([])
  const [before, setBefore] = useState(null)
  const [status, setStatus] = useState('Connecting…')
  const [online, setOnline] = useState(false)
  const [historyReady, setHistoryReady] = useState(false)
  const [loadingOlder, setLoadingOlder] = useState(false)
  const [historyError, setHistoryError] = useState('')
  const [sendError, setSendError] = useState('')
  const [draft, setDraft] = useState('')
  const [sending, setSending] = useState(false)
  const socket = useRef(null)
  const pending = useRef(null)
  const retry = useRef(null)
  const olderRequest = useRef(null)
  const transcript = useRef(null)
  const olderPosition = useRef(null)
  const stickToBottom = useRef(true)

  function finishSend(clientMessageId, error) {
    const entry = pending.current
    if (!entry || entry.clientMessageId !== clientMessageId) return
    clearTimeout(entry.timeout)
    pending.current = null
    setSending(false)
    if (error) {
      setSendError(error)
    } else {
      retry.current = null
      setDraft('')
      setSendError('')
    }
  }

  useEffect(() => {
    let stopped = false
    let latestRequest = null
    let buffered = null
    let terminal = false

    async function refreshHistory() {
      latestRequest?.abort()
      olderRequest.current?.abort()
      const request = new AbortController()
      latestRequest = request
      buffered = []
      setHistoryReady(false)
      try {
        const page = await loadChatHistory(developerKey, null, request.signal)
        if (stopped || request.signal.aborted) return
        const next = mergeMessages(page.messages, buffered)
        setMessages(next)
        setBefore(page.before ?? null)
        setHistoryError('')
        setHistoryReady(true)
      } catch (error) {
        if (!stopped && !request.signal.aborted) setHistoryError(error.message)
      } finally {
        if (latestRequest === request) {
          latestRequest = null
          buffered = null
        }
      }
    }

    const url = new URL('/ws/chat', window.location.href)
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
    const client = new Client({
      brokerURL: url.href,
      connectHeaders: { 'X-CSRF-TOKEN': csrfToken },
      reconnectDelay: 2500,
      connectionTimeout: 8000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      onConnect: () => {
        if (stopped) return
        client.subscribe('/user/queue/chat', frame => {
          if (stopped) return
          const message = JSON.parse(frame.body)
          if (message.senderKey !== developerKey && message.recipientKey !== developerKey) return
          if (buffered) buffered.push(message)
          setMessages(current => mergeMessages(current, [message]))
          if (message.recipientKey === developerKey) finishSend(message.clientMessageId)
        })
        client.subscribe('/user/queue/chat-errors', frame => {
          if (stopped) return
          const error = JSON.parse(frame.body)
          finishSend(error.clientMessageId, error.message)
        })
        const ready = client.subscribe('/app/chat.ready', () => {
          if (stopped) return
          ready.unsubscribe()
          setOnline(true)
          setStatus('Live')
          refreshHistory()
        })
      },
      onStompError: () => {
        if (stopped) return
        terminal = true
        setOnline(false)
        setStatus('Chat authorization expired. Refresh and sign in again.')
        finishSend(pending.current?.clientMessageId, 'Message was not confirmed.')
        void client.deactivate()
      },
      onWebSocketClose: event => {
        if (stopped || terminal) return
        setOnline(false)
        finishSend(pending.current?.clientMessageId, 'Message was not confirmed. Send it again to retry.')
        if (event.code === 1008) {
          setStatus('Your session ended. Refresh and sign in again.')
          void client.deactivate()
        } else {
          setStatus('Reconnecting…')
        }
      },
    })
    socket.current = client
    refreshHistory()
    client.activate()

    return () => {
      stopped = true
      latestRequest?.abort()
      olderRequest.current?.abort()
      clearTimeout(pending.current?.timeout)
      pending.current = null
      socket.current = null
      void client.deactivate()
    }
  }, [developerKey, csrfToken])

  useLayoutEffect(() => {
    const box = transcript.current
    if (olderPosition.current !== null) {
      box.scrollTop = box.scrollHeight - olderPosition.current
      olderPosition.current = null
    } else if (stickToBottom.current) {
      box.scrollTop = box.scrollHeight
    }
  }, [messages])

  async function loadOlder() {
    const request = new AbortController()
    olderRequest.current = request
    setLoadingOlder(true)
    try {
      const page = await loadChatHistory(developerKey, before, request.signal)
      if (request.signal.aborted) return
      const box = transcript.current
      olderPosition.current = box.scrollHeight - box.scrollTop
      setMessages(current => mergeMessages(current, page.messages))
      setBefore(page.before ?? null)
      setHistoryError('')
    } catch (error) {
      if (!request.signal.aborted) setHistoryError(error.message)
    } finally {
      if (olderRequest.current === request) {
        olderRequest.current = null
        setLoadingOlder(false)
      }
    }
  }

  function send(event) {
    event.preventDefault()
    const body = draft.trim()
    const client = socket.current
    if (!body || !online || !client?.connected || pending.current) return

    const entry = retry.current?.body === body ? retry.current :
      { recipientKey: developerKey, clientMessageId: crypto.randomUUID(), body }
    retry.current = entry
    stickToBottom.current = true
    setSending(true)
    setSendError('')
    const timeout = setTimeout(() => {
      finishSend(entry.clientMessageId, 'Message was not confirmed. Send it again to retry.')
    }, 8000)
    pending.current = { ...entry, timeout }
    try {
      client.publish({ destination: '/app/chat.send', headers: { 'content-type': 'application/json' },
        body: JSON.stringify(entry) })
    } catch {
      finishSend(entry.clientMessageId, 'Could not send your message. Try again when chat reconnects.')
    }
  }

  return (
    <section className="chat-panel" aria-labelledby="chat-title">
      <div className="chat-heading">
        <div>
          <h2 id="chat-title">Chat with {label}</h2>
          <p role="status" className="chat-status" data-online={online}>{status}</p>
        </div>
        <div className="chat-heading-actions">
          <VoiceCallButton developer={partner} />
          <button type="button" className="secondary chat-close" aria-label="Close chat" onClick={close}>
            <X size={18} />
          </button>
        </div>
      </div>
      {historyError && <p role="alert" className="warning">{historyError}</p>}
      <div ref={transcript} className="chat-transcript"
        onScroll={event => {
          const box = event.currentTarget
          stickToBottom.current = box.scrollHeight - box.scrollTop - box.clientHeight < 48
        }}>
        {before && <button type="button" className="secondary chat-earlier" onClick={loadOlder}
          disabled={loadingOlder || !historyReady}>{loadingOlder ? 'Loading…' : 'Load earlier messages'}</button>}
        {!messages.length && !historyError && <p className="chat-empty">
          {historyReady ? 'Send a message to start the conversation.' : 'Loading messages…'}
        </p>}
        <ol className="chat-messages" aria-label="Chat messages" aria-live="polite">
          {messages.map(message => {
            const own = message.senderKey !== developerKey
            return <li key={message.id} className={own ? 'chat-message chat-own' : 'chat-message'}>
              <span className="chat-author">{own ? 'You' : label}</span>
              <p>{message.body}</p>
              <time dateTime={message.createdAt}>{formatTime.format(new Date(message.createdAt))}</time>
            </li>
          })}
        </ol>
      </div>
      <form className="chat-compose" onSubmit={send}>
        <textarea aria-label="Message" placeholder="Write a message…" value={draft} maxLength={MAX_LENGTH}
          rows={2} disabled={sending} onChange={event => setDraft(event.target.value)} />
        <button type="submit" className="primary" disabled={!online || !draft.trim() || sending}>
          <Send size={17} aria-hidden="true" />{sending ? 'Sending…' : 'Send'}
        </button>
      </form>
      {sendError && <p role="alert" className="warning">{sendError}</p>}
    </section>
  )
}
