import { useEffect, useRef, useState } from 'react'
import { Client } from '@stomp/stompjs'
import { createVoicePeer } from './voicePeer'

const messages = {
  BUSY: 'This developer is already in a call.',
  OFFLINE: 'This developer needs DevPartner open to receive a call.',
  CONNECTION_REQUIRED: 'You can call after the connection request is accepted.',
  RELAY_NOT_CONFIGURED: 'Internet calling is unavailable until a TURN relay is configured.',
  DECLINED: 'Call declined.',
  NO_ANSWER: 'No answer.',
  DISCONNECTED: 'The other developer disconnected.',
  HUNG_UP: 'Call ended.',
  NETWORK_FAILED: 'The voice connection could not be established.',
  ANSWERED_ELSEWHERE: 'This call was answered in another tab.',
  UNAVAILABLE: 'This call is no longer available.',
}

function microphoneError(error) {
  if (error?.name === 'NotAllowedError') return 'Allow microphone access to make or answer calls.'
  if (error?.name === 'NotFoundError') return 'Connect a microphone to make or answer calls.'
  return 'DevPartner could not open your microphone.'
}

function stopAudio(stream) {
  stream?.getTracks().forEach(track => track.stop())
}

export default function useVoiceCall(csrfToken) {
  const [online, setOnline] = useState(false)
  const [call, setCall] = useState(null)
  const [notice, setNotice] = useState('')
  const [remoteAudio, setRemoteAudio] = useState(null)
  const current = useRef(null)
  const socket = useRef(null)
  const supported = Boolean(globalThis.RTCPeerConnection && navigator.mediaDevices?.getUserMedia)

  function show(entry, phase) {
    entry.phase = phase
    setCall({ name: entry.name, phase, muted: entry.muted })
  }

  function makeEntry(id, name, caller, phase) {
    return { id, name, caller, phase, muted: false, negotiated: Promise.resolve() }
  }

  function publish(entry, action, data) {
    if (!socket.current?.connected) throw new Error('The call server is disconnected.')
    socket.current.publish({
      destination: '/app/voice.signal',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ callId: entry.id, action, ...data }),
    })
  }

  function dispose(entry) {
    if (!entry) return
    clearTimeout(entry.timer)
    clearTimeout(entry.disconnectTimer)
    entry.request?.abort()
    entry.peer?.close()
    stopAudio(entry.stream)
  }

  function finish(entry, text, action) {
    if (current.current !== entry) return
    current.current = null
    if (action && entry.invited && socket.current?.connected) {
      try { publish(entry, action) } catch { /* Socket disconnect also releases the server state. */ }
    }
    dispose(entry)
    setCall(null)
    setRemoteAudio(null)
    setNotice(text)
  }

  function deadline(entry, timeout, text) {
    clearTimeout(entry.timer)
    entry.timer = setTimeout(() => finish(entry, text, 'HANG_UP'), timeout)
  }

  async function openPeer(entry) {
    const request = new AbortController()
    entry.request = request
    const response = await fetch('/api/me/voice/' + entry.id + '/ice', { signal: request.signal, cache: 'no-store' })
    if (!response.ok) throw new Error('Could not load the call network settings.')
    const config = await response.json()
    if (current.current !== entry) return
    entry.peer = createVoicePeer(config, entry.stream, {
      signal: (action, data) => {
        if (current.current === entry) {
          try { publish(entry, action, data) } catch { finish(entry, 'The call server disconnected.') }
        }
      },
      onAudio: audio => {
        if (current.current === entry) setRemoteAudio(audio)
      },
      onState: state => {
        if (current.current !== entry) return
        clearTimeout(entry.disconnectTimer)
        if (state === 'connected') {
          clearTimeout(entry.timer)
          show(entry, 'live')
        } else if (state === 'failed') {
          finish(entry, messages.NETWORK_FAILED, 'HANG_UP')
        } else if (state === 'disconnected') {
          show(entry, 'reconnecting')
          entry.disconnectTimer = setTimeout(() => finish(entry, 'The voice connection dropped.', 'HANG_UP'), 10_000)
        }
      },
    })
    if (entry.caller) await entry.peer.offer()
  }

  function handleEvent(event) {
    const entry = current.current
    if (event.type === 'INCOMING') {
      if (entry && !['preparing', 'dialing'].includes(entry.phase)) return
      if (entry) dispose(entry)
      const incoming = makeEntry(event.callId, event.peerName || 'Developer', false, 'incoming')
      incoming.invited = true
      current.current = incoming
      setNotice('')
      show(incoming, 'incoming')
      return
    }
    if (!entry || event.callId !== entry.id) return

    if (event.type === 'ERROR' || event.type === 'ENDED') {
      finish(entry, messages[event.reason] || 'The call ended.')
    } else if (event.type === 'RINGING') {
      show(entry, 'ringing')
    } else if (['ACCEPTED', 'OFFER', 'ANSWER', 'ICE'].includes(event.type)) {
      entry.negotiated = entry.negotiated.then(async () => {
        if (current.current !== entry) return
        if (event.type === 'ACCEPTED') {
          show(entry, 'connecting')
          deadline(entry, 45_000, messages.NETWORK_FAILED)
          await openPeer(entry)
        } else if (entry.peer) {
          await entry.peer.receive(event)
        }
      }).catch(() => {
        if (current.current === entry) finish(entry, messages.NETWORK_FAILED, 'HANG_UP')
      })
    }
  }

  useEffect(() => {
    if (!csrfToken) return
    let stopped = false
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
        client.subscribe('/user/queue/voice', frame => {
          if (!stopped) handleEvent(JSON.parse(frame.body))
        })
        const ready = client.subscribe('/app/voice.ready', () => {
          if (stopped) return
          ready.unsubscribe()
          setOnline(true)
        })
      },
      onStompError: () => {
        if (stopped) return
        setOnline(false)
        if (current.current) finish(current.current, 'The call session ended. Sign in again to retry.')
        void client.deactivate()
      },
      onWebSocketClose: event => {
        if (stopped) return
        setOnline(false)
        if (current.current) finish(current.current, 'The call server disconnected.')
        if (event.code === 1008) void client.deactivate()
      },
    })
    socket.current = client
    client.activate()
    return () => {
      stopped = true
      dispose(current.current)
      current.current = null
      socket.current = null
      void client.deactivate()
    }
  }, [csrfToken])

  async function start(developer) {
    if (!online || !supported || current.current) return
    const entry = makeEntry(crypto.randomUUID(), developer.name || developer.username || 'Developer', true, 'preparing')
    current.current = entry
    setNotice('')
    show(entry, 'preparing')
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true }, video: false })
      if (current.current !== entry) { stopAudio(stream); return }
      entry.stream = stream
    } catch (error) {
      finish(entry, microphoneError(error))
      return
    }
    try {
      show(entry, 'dialing')
      publish(entry, 'INVITE', { recipientKey: developer.developerKey })
      entry.invited = true
      deadline(entry, 38_000, messages.NO_ANSWER)
    } catch {
      finish(entry, 'The call server disconnected.')
    }
  }

  async function accept() {
    const entry = current.current
    if (!entry || entry.phase !== 'incoming' || !supported) return
    show(entry, 'answering')
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true }, video: false })
      if (current.current !== entry) { stopAudio(stream); return }
      entry.stream = stream
    } catch (error) {
      finish(entry, microphoneError(error), 'DECLINE')
      return
    }
    try {
      publish(entry, 'ACCEPT')
      deadline(entry, 8_000, 'Could not answer this call.')
    } catch {
      finish(entry, 'The call server disconnected.')
    }
  }

  function end() {
    const entry = current.current
    if (!entry) return
    const decline = entry.phase === 'incoming'
    finish(entry, decline ? messages.DECLINED : messages.HUNG_UP, decline ? 'DECLINE' : 'HANG_UP')
  }

  function toggleMute() {
    const entry = current.current
    if (!entry?.stream) return
    entry.muted = !entry.muted
    entry.stream.getAudioTracks().forEach(track => { track.enabled = !entry.muted })
    show(entry, entry.phase)
  }

  return { call, notice, remoteAudio, online, supported, start, accept, end, toggleMute,
    dismiss: () => setNotice('') }
}
