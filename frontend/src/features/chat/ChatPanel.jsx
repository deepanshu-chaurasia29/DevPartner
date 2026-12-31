import { Fragment, memo, useEffect, useLayoutEffect, useRef, useState } from 'react'
import { useRealtime } from '../../shared/api/Realtime'
import { Ellipsis, Send, X } from 'lucide-react'
import RelationshipActions from '../connections/RelationshipActions'
import { markRead, loadChatHistory } from '../../shared/api/api'
import { VoiceCallButton } from '../calls/VoiceCalling'
import Avatar from '../../shared/components/Avatar'
import { mergeMessages } from './messages'
import WorkspaceLink from '../../shared/components/WorkspaceLink'

const MAX_LENGTH = 2000
const nearBottom = box => box.scrollHeight - box.scrollTop - box.clientHeight < 48
const formatTime = new Intl.DateTimeFormat(undefined, { timeStyle: 'short' })
const formatDay = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' })

// Typing in the composer should not reformat every message and date.
const MessageList = memo(function MessageList({ messages, developerKey, label }) {
  return <ol className="chat-messages" aria-label="Chat messages" aria-live="polite">
    {messages.map((message, index) => {
      const own = message.senderKey !== developerKey
      const sentAt = new Date(message.createdAt)
      const startsDay = !index || sentAt.toDateString() !== new Date(messages[index - 1].createdAt).toDateString()
      return <Fragment key={message.id}>
        {startsDay && <li className="chat-day">{formatDay.format(sentAt)}</li>}
        <li className={own ? 'chat-message chat-own' : 'chat-message'}>
          <span className="visually-hidden">{own ? 'You' : label}</span>
          <p>{message.body}</p>
          <time dateTime={message.createdAt}>{formatTime.format(sentAt)}</time>
        </li>
      </Fragment>
    })}
  </ol>
})

export default function ChatPanel({ partner, close, navigate, csrf }) {
  const { client, drafts } = useRealtime()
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
  const [draft, setDraft] = useState(() => drafts.get(developerKey)?.text ?? '')
  const tooLong = draft.length > MAX_LENGTH
  const [sending, setSending] = useState(false)
  const loadedHistory = useRef(false)
  const pending = useRef(null)
  const retry = useRef(drafts.get(developerKey)?.retry ?? null)
  const olderRequest = useRef(null)
  const retryHistory = useRef(null)
  const transcript = useRef(null)
  const olderPosition = useRef(null)
  const stickToBottom = useRef(true)

  const lastReceived = messages.findLast(message => message.senderKey === developerKey)?.id
  useEffect(() => {
    const box = transcript.current
    if (!historyReady || !lastReceived || !box) return
    let acknowledged = false
    const readVisible = () => {
      // Reading older messages should leave new arrivals unread until they come into view.
      if (document.hidden || acknowledged || !nearBottom(box)) return
      acknowledged = true
      markRead(developerKey, lastReceived, csrf).catch(() => { acknowledged = false })
    }
    readVisible()
    document.addEventListener('visibilitychange',readVisible)
    box.addEventListener('scroll', readVisible, {passive:true})
    return () => {
      document.removeEventListener('visibilitychange',readVisible)
      box.removeEventListener('scroll', readVisible)
    }
  }, [historyReady, developerKey, lastReceived, csrf])

  function editDraft(text) {
    if (retry.current?.body !== text.trim()) retry.current = null
    if (text) drafts.set(developerKey, { text, retry: retry.current })
    else drafts.delete(developerKey)
    setDraft(text)
  }

  function finishSend(clientMessageId, error) {
    const entry = pending.current
    if (!clientMessageId || retry.current?.clientMessageId !== clientMessageId) return
    clearTimeout(entry?.timeout)
    pending.current = null
    setSending(false)
    if (error) {
      setSendError(error)
    } else {
      retry.current = null
      editDraft('')
      setSendError('')
    }
  }

  useEffect(() => {
    let stopped = false
    let latestRequest = null

    async function refreshHistory() {
      latestRequest?.abort()
      olderRequest.current?.abort()
      const request = new AbortController()
      latestRequest = request
      setHistoryReady(false)
      setHistoryError('')
      try {
        const page = await loadChatHistory(developerKey, null, request.signal)
        if (stopped || request.signal.aborted) return
        // A live message may have arrived while this page was loading or unavailable.
        setMessages(current => mergeMessages(current, page.messages))
        const confirmed = retry.current && page.messages.find(message => message.recipientKey === developerKey
          && message.clientMessageId === retry.current?.clientMessageId)
        if (confirmed) finishSend(confirmed.clientMessageId)
        setBefore(page.before ?? null)
        setHistoryError('')
        loadedHistory.current = true
        setHistoryReady(true)
      } catch (error) {
        if (!stopped && !request.signal.aborted) setHistoryError(error.message)
      } finally {
        if (latestRequest === request) latestRequest = null
      }
    }

    retryHistory.current = refreshHistory
    let messagesSubscription
    let errorsSubscription
    let ready
    if (client?.connected) {
      messagesSubscription = client.subscribe('/user/queue/chat', frame => {
        if (stopped) return
        const message = JSON.parse(frame.body)
        if (message.senderKey !== developerKey && message.recipientKey !== developerKey) return
        setMessages(current => mergeMessages(current, [message]))
        if (message.recipientKey === developerKey) finishSend(message.clientMessageId)
      })
      errorsSubscription = client.subscribe('/user/queue/chat-errors', frame => {
        if (stopped) return
        const error = JSON.parse(frame.body)
        finishSend(error.clientMessageId, error.message)
      })
      ready = client.subscribe('/app/chat.ready', () => {
        if (stopped) return
        ready.unsubscribe()
        ready = null
        setOnline(true)
        setStatus('Live')
        refreshHistory()
      })
    } else {
      setOnline(false)
      setStatus(previous => previous === 'Live' ? 'Reconnecting…' : previous)
      if (pending.current) finishSend(pending.current.clientMessageId, 'Message was not confirmed. Send it again to retry.')
      // Keep already loaded history visible until the subscription is ready again.
      if (!loadedHistory.current) refreshHistory()
    }

    return () => {
      stopped = true
      retryHistory.current = null
      latestRequest?.abort()
      olderRequest.current?.abort()
      clearTimeout(pending.current?.timeout)
      if (client?.connected) {
        messagesSubscription?.unsubscribe()
        errorsSubscription?.unsubscribe()
        ready?.unsubscribe()
      }
    }
  }, [developerKey, client])

  useLayoutEffect(() => {
    const box = transcript.current
    if (olderPosition.current !== null) {
      box.scrollTop = box.scrollHeight - olderPosition.current
      olderPosition.current = null
    } else if (stickToBottom.current) {
      box.scrollTop = box.scrollHeight
    }
  }, [messages])

  // Keep the newest message visible as the call controls open and close.
  useLayoutEffect(() => {
    const box = transcript.current
    const observer = new ResizeObserver(() => {
      if (stickToBottom.current) box.scrollTop = box.scrollHeight
    })
    observer.observe(box)
    return () => observer.disconnect()
  }, [])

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
    if (tooLong || !body || !online || !client?.connected || pending.current) return

    const entry = retry.current?.body === body ? retry.current :
      { recipientKey: developerKey, clientMessageId: crypto.randomUUID(), body }
    retry.current = entry
    drafts.set(developerKey, { text: draft, retry: entry })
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
        <WorkspaceLink className="chat-partner visitor-link" to={'/profiles/' + developerKey} navigate={navigate}>
          <Avatar user={partner} />
          <div>
            <h2 id="chat-title"><span className="visually-hidden">Chat with </span>{partner.name || label}</h2>
            <div className="chat-meta">
              <span role="status" className="chat-status" data-online={online && (historyReady || !historyError)}>
                {online && historyError && !historyReady ? 'History unavailable' : status}
              </span>
              <span className="chat-profile-label">View profile</span>
            </div>
          </div>
        </WorkspaceLink>
        <div className="chat-heading-actions">
          {partner.calls !== 'private' && <VoiceCallButton developer={partner} />}
          <button type="button" className="secondary chat-close" aria-label="Close chat" onClick={close}>
            <X size={18} />
          </button>
        </div>
      </div>
      <details className="chat-safety">
        <summary title="Manage connection"><Ellipsis size={21} aria-hidden="true"/><span className="visually-hidden">Manage connection</span></summary>
        <RelationshipActions id={developerKey} state="connected" csrf={csrf} done={close} />
      </details>
      {historyError && <p role="alert" className="warning">{historyError}{' '}
        <button type="button" className="history-retry" disabled={loadingOlder}
          onClick={() => historyReady ? loadOlder() : retryHistory.current?.()}>Retry</button>
      </p>}
      <div ref={transcript} className="chat-transcript"
        onScroll={event => {
          const box = event.currentTarget
          stickToBottom.current = nearBottom(box)
        }}>
        {before && <button type="button" className="secondary chat-earlier" onClick={loadOlder}
          disabled={loadingOlder || !historyReady}>{loadingOlder ? 'Loading…' : 'Load earlier messages'}</button>}
        {!messages.length && !historyError && <p className="chat-empty">
          {historyReady ? 'Send a message to start the conversation.' : 'Loading messages…'}
        </p>}
        <MessageList messages={messages} developerKey={developerKey} label={label} />
      </div>
      {partner.messages === 'private' ? <p className="chat-empty">This developer has paused new messages.</p> : <form className="chat-compose" onSubmit={send}>
        <textarea aria-label="Message" placeholder="Write a message…" value={draft}
          aria-invalid={tooLong} aria-describedby={draft.length >= MAX_LENGTH - 100 ? 'message-length' : undefined}
          rows={1} disabled={sending} onChange={event => editDraft(event.target.value)} />
        <button type="submit" className="primary" disabled={tooLong || !online || !draft.trim() || sending}>
          <Send size={17} aria-hidden="true" />{sending ? 'Sending…' : 'Send'}
        </button>
      </form>}
      {draft.length >= MAX_LENGTH - 100 && <p id="message-length" role="status" className={tooLong ? 'warning' : 'caption'}>
        {draft.length} / {MAX_LENGTH}{tooLong && ' — Shorten your message before sending.'}
      </p>}
      {sendError && <p role="alert" className="warning">{sendError}</p>}
    </section>
  )
}
