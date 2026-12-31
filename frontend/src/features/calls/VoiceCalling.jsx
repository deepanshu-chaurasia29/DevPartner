import { createContext, useContext, useEffect, useRef, useState } from 'react'
import { Mic, MicOff, Phone, PhoneOff, X } from 'lucide-react'
import useVoiceCall from './useVoiceCall'

const VoiceContext = createContext(null)
const statuses = {
  preparing: 'Waiting for microphone access',
  dialing: 'Starting call',
  ringing: 'Ringing',
  incoming: 'Incoming voice call',
  answering: 'Waiting for microphone access',
  connecting: 'Connecting',
  live: 'Voice call connected',
  reconnecting: 'Reconnecting',
}

export default function VoiceCalling({ children, scrollRef }) {
  const voice = useVoiceCall()
  return <VoiceContext.Provider value={voice}>
    <div className="session-shell">
      <div ref={scrollRef} className="session-scroll">{children}</div>
      <CallControls voice={voice} />
    </div>
  </VoiceContext.Provider>
}

export function VoiceCallButton({ developer }) {
  const voice = useContext(VoiceContext)
  if (!voice) return null
  const name = developer.name || developer.username || 'developer'
  const unavailable = !voice.supported ? 'Voice calls need HTTPS and a browser with microphone support.'
    : !voice.online ? 'Connecting to the call server.' : voice.call ? 'Finish your current call first.' : ''
  return <button type="button" className="secondary chat-call"
    disabled={Boolean(unavailable)} title={unavailable || undefined} aria-label={'Voice call with ' + name}
    onClick={() => voice.start(developer)}>
    <Phone size={16} aria-hidden="true" />Call
  </button>
}

function CallControls({ voice }) {
  const audio = useRef(null)
  const [playBlocked, setPlayBlocked] = useState(false)
  const stream = voice.remoteAudio

  useEffect(() => {
    const player = audio.current
    let stopped = false
    player.srcObject = stream
    setPlayBlocked(false)
    if (stream) player.play().catch(() => {
      if (!stopped) setPlayBlocked(true)
    })
    return () => {
      stopped = true
      player.srcObject = null
    }
  }, [stream])

  const call = voice.call
  return <>
    <audio hidden ref={audio} autoPlay />
    {call
      ? <section className="voice-card" aria-labelledby="voice-call-title">
          <div className="voice-card-heading">
            <Phone size={20} aria-hidden="true" />
            <div>
              <h2 id="voice-call-title">{call.name}</h2>
              <p role="status">{statuses[call.phase]}</p>
            </div>
          </div>
          <div className="voice-actions">
            {call.phase === 'incoming'
              ? <>
                  <button type="button" className="voice-end" onClick={voice.end}>
                    <PhoneOff size={16} aria-hidden="true" />Decline
                  </button>
                  <button type="button" className="voice-accept" onClick={voice.accept} disabled={!voice.supported}>
                    <Phone size={16} aria-hidden="true" />Accept
                  </button>
                </>
              : <>
                  {['connecting', 'live', 'reconnecting'].includes(call.phase) &&
                    <button type="button" className="secondary voice-mute" aria-pressed={call.muted} onClick={voice.toggleMute}>
                      {call.muted ? <MicOff size={16} aria-hidden="true" /> : <Mic size={16} aria-hidden="true" />}
                      {call.muted ? 'Unmute' : 'Mute'}
                    </button>}
                  <button type="button" className="voice-end" onClick={voice.end}>
                    <PhoneOff size={16} aria-hidden="true" />Hang up
                  </button>
                </>}
            {playBlocked &&
              <button type="button" className="secondary voice-mute" onClick={() =>
                audio.current.play().then(() => setPlayBlocked(false)).catch(() => {})}>Play audio</button>}
          </div>
          {call.phase === 'incoming' && !voice.supported &&
            <p className="voice-help">Use a browser with microphone access over HTTPS to answer.</p>}
        </section>
      : voice.notice && <div className="voice-card voice-notice">
          <p role="status">{voice.notice}</p>
          <button type="button" className="secondary chat-close" onClick={voice.dismiss} aria-label="Dismiss call notice">
            <X size={16} aria-hidden="true" />
          </button>
        </div>}
  </>
}
