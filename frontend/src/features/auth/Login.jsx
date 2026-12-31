import { useRef, useState } from 'react'
import { ArrowRight, CircleHelp, CodeXml, MessagesSquare, PhoneCall, UsersRound, X } from 'lucide-react'
import { FaGithub } from 'react-icons/fa6'
import { FcGoogle } from 'react-icons/fc'
import Brand from '../../shared/components/Brand'
import artwork from '../../assets/community-pair.png?w=480;800;1080&format=webp&quality=83&as=img'

const providers = {
  github: { name: 'GitHub', icon: FaGithub },
  google: { name: 'Google', icon: FcGoogle },
}
const signInErrors = new Map([
  ['session-expired', 'Your sign-in session expired. Start again with Continue with Google or GitHub.'],
  ['cancelled', 'Sign-in was cancelled. You can try again below.'],
  ['failed', 'Sign-in could not be completed. Please try again.'],
])
const signInError = signInErrors.get(new URLSearchParams(location.search).get('signin'))

// Explain the invitation flow before someone chooses a sign-in provider.
function HowItWorks() {
  const dialog = useRef(null)
  return <>
    <button className="about-link" aria-haspopup="dialog" onClick={() => dialog.current.showModal()}>
      <CircleHelp size={18} aria-hidden="true" />How it works
    </button>
    <dialog ref={dialog} className="guide" aria-labelledby="guide-title">
      <div className="guide-heading">
        <h2 id="guide-title">How DevPartner works</h2>
        <button type="button" aria-label="Close" onClick={() => dialog.current.close()}><X size={20} /></button>
      </div>
      <ol>
        <li><CodeXml aria-hidden="true" /><div><strong>Share your skills</strong>
          <p>Add skills like Java or CAD and tell people what you want to work on.</p></div></li>
        <li><UsersRound aria-hidden="true" /><div><strong>Find a partner</strong>
          <p>Find someone to practice with or ask for an introduction to a teammate who has a skill you need.</p></div></li>
        <li><MessagesSquare aria-hidden="true" /><div><strong>Start practicing</strong>
          <p>Once a request is accepted, open Connections to chat or start a voice call.</p></div></li>
      </ol>
      <form method="dialog"><button className="primary">Got it</button></form>
    </dialog>
  </>
}

export default function Login({ available, preview, offline }) {
  const [setup, setSetup] = useState(null)
  return (
    <div className="welcome">
      <header className="welcome-header"><Brand /><HowItWorks /></header>
      <main className="login-card">
        <div className="illustration">
          <svg className="sketch" aria-hidden="true" viewBox="0 0 148 88">
            <path d="M4 77Q26 23 65 28C100 33 83 69 65 48C46 26 97 -7 138 19M119 24L140 20L130 3" />
          </svg>
          <img className="artwork" src={artwork.src} srcSet={artwork.srcset}
            sizes="(max-width: 760px) 310px, (max-width: 1250px) 52vw, 650px"
            width={artwork.w} height={artwork.h} fetchPriority="high"
            alt="Two developers working through code together" />
        </div>
        <section className="login-content">
          <h1>Find your<br /><span>teammate.<svg viewBox="0 0 260 18" aria-hidden="true" preserveAspectRatio="none">
            <path d="M3 14C64 0 184 -2 256 10C191 7 98 8 7 17Z" />
          </svg></span></h1>
          <p className="subtitle">Meet engineering students who share your interests. Practice together, build a project or team up for a hackathon.</p>
          {offline && <p className="warning" role="alert">We couldn't reach DevPartner. <a href="/">Try again</a>.</p>}
          {!offline && !import.meta.env.DEV && !available.google && !available.github &&
            <p className="warning" role="alert">Sign-in is temporarily unavailable. Please try again later.</p>}
          {!offline && signInError && <p className="warning" role="alert">{signInError}</p>}
          {new URLSearchParams(location.search).has('unlinked') && <p role="status" className="section-note">Login disconnected. Sign in with your remaining account.</p>}
          <div className="auth-buttons">
            {Object.entries(providers).map(([id, { name, icon: Icon }]) => {
              if (!import.meta.env.DEV && !available[id]) return null
              const contents = <><Icon size={22} aria-hidden="true" />Continue with {name}<ArrowRight className="provider-arrow" size={19} aria-hidden="true" /></>
              return available[id] ?
                <a className={'auth ' + id} key={id} href={'/oauth2/authorization/' + id}>{contents}</a> :
                <button className={'auth ' + id} key={id} disabled={offline} onClick={() => setSetup(id)}>{contents}</button>
            })}
          </div>
          {preview && <>
            <button className="preview-link" onClick={preview}>Try a demo profile <ArrowRight size={17} /></button>
            <p className="caption">Demo changes stay in this tab only.</p>
          </>}
          {import.meta.env.DEV && setup && <Setup provider={setup} close={() => setSetup(null)} />}
        </section>
      </main>
      <ul className="welcome-features" aria-label="What you can do on DevPartner">
        <li><span><UsersRound aria-hidden="true" /></span><div><strong>Find a match</strong><p>Search by skill, from Java to CAD.</p></div></li>
        <li><span><MessagesSquare aria-hidden="true" /></span><div><strong>Chat privately</strong><p>Message each other after you connect.</p></div></li>
        <li><span><PhoneCall aria-hidden="true" /></span><div><strong>Talk it through</strong><p>Start a voice call right in your browser.</p></div></li>
      </ul>
    </div>
  )
}

function Setup({ provider, close }) {
  const { name, icon: Icon } = providers[provider]
  return (
    <dialog ref={node => { if (node && !node.open) node.showModal() }} onClose={close} aria-labelledby="setup-title">
      <Icon size={32} />
      <h2 id="setup-title">Set up {name} sign-in</h2>
      <p>This local app needs a {name} client ID and secret. Register the callback below, add the credentials to <code>backend/.env</code>, then restart the API.</p>
      <code className="callback">{location.origin}/login/oauth2/code/{provider}</code>
      <form method="dialog"><button className="primary">Got it</button></form>
    </dialog>
  )
}
